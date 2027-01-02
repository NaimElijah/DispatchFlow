"""A lane: the HTTP process's side of one solver worker (ADR-051, ADR-199).

The lane starts the worker, gives it one job at a time, and kills and replaces it when a job passes
its deadline, the worker dies, or a job or its answer can't cross the pipe. A worker that can't load
is started again after a pause. The lane's state changes only on the event loop, so it needs no
lock; what blocks, starting a process and waiting on its pipe, runs in a thread.
"""

import asyncio
import contextvars
import multiprocessing
from collections.abc import Coroutine
from contextlib import suppress
from enum import Enum, auto
from multiprocessing.connection import wait
from typing import Any

import structlog

from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel
from dispatchflow_optimizer.adapters.inbound.worker.messages import (
    Answer,
    Job,
    Ready,
)
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget
from dispatchflow_optimizer.application.ports import Budget, TimeLimit

_log = structlog.stdlib.get_logger(__name__)


class LaneNotReadyError(Exception):
    """The lane can't take a job now: it runs one, its worker hasn't loaded, or it is stopped."""


class SolveOverranError(Exception):
    """The job passed its deadline, and its worker was killed (BR-32)."""


class WorkerDiedError(Exception):
    """The worker ended before it answered, or the job or its answer could not cross the pipe."""


def deadline_seconds(budget: Budget, grace_seconds: float, longest_limit_seconds: float) -> float:
    """Returns how long a job may run before its worker is killed (ADR-199 decision 2).

    Args:
        budget: The job's budget.
        grace_seconds: How long past its limit a job may run.
        longest_limit_seconds: The limit a solution or iteration budget counts as.

    Returns:
        The limit plus the grace.
    """
    limit = budget.seconds if isinstance(budget, TimeLimit) else longest_limit_seconds
    return limit + grace_seconds


class _State(Enum):
    STARTING = auto()
    IDLE = auto()
    BUSY = auto()
    STOPPED = auto()


class Lane:
    """One worker process and the one job it may run.

    Every method but the constructor is called on the event loop that runs the lane.
    """

    def __init__(
        self,
        name: str,
        target: WorkerTarget,
        log_format: LogFormat,
        log_level: LogLevel,
        *,
        grace_seconds: float,
        longest_limit_seconds: float,
        restart_pause_seconds: float,
    ) -> None:
        """Describes the lane; `start` starts its worker.

        Args:
            name: The lane's name in the log, such as `daily`.
            target: What the worker process runs.
            log_format: The worker's console format.
            log_level: The lowest level the worker writes.
            grace_seconds: How long past its limit a job may run.
            longest_limit_seconds: The limit a solution or iteration budget counts as, since it
                bounds no time (ADR-199 decision 2).
            restart_pause_seconds: How long after a worker fails to load the next is started.
        """
        self._name = name
        self._target = target
        self._log_format = log_format
        self._log_level = log_level
        self._grace_seconds = grace_seconds
        self._longest_limit_seconds = longest_limit_seconds
        self._restart_pause_seconds = restart_pause_seconds
        self._stopping = asyncio.Event()
        self._state = _State.STARTING
        self._worker: _Worker | None = None
        # The loop keeps only a weak reference to a task, so the lane holds its own.
        self._tasks: set[asyncio.Task[Any]] = set()

    def check_ready_and_replace_dead_worker(self) -> bool:
        """Replaces an idle worker found dead, so a health check that polls this mends the lane.

        Returns:
            Whether the worker has loaded; true during a job, since a busy worker has loaded.
        """
        self._replace_dead_worker()
        return self._state in (_State.IDLE, _State.BUSY)

    def start(self) -> None:
        """Starts the worker without waiting for it to load."""
        self._start_worker(None)

    async def stop(self) -> None:
        """Kills the worker, whatever it is doing, and waits until it is gone."""
        self._state = _State.STOPPED
        self._stopping.set()
        if self._worker is not None:
            self._worker.kill()
        await asyncio.gather(*self._tasks)
        if self._worker is not None:
            await asyncio.to_thread(self._worker.kill_and_clean_up)
            self._worker = None

    async def solve(self, job: Job) -> Answer:
        """Runs one job on the worker.

        A caller that is cancelled leaves the job running, and the lane busy until it ends
        (ADR-199 decision 4).

        Args:
            job: The solve to run.

        Returns:
            The worker's answer.

        Raises:
            LaneNotReadyError: At once, if the lane can't take a job.
            SolveOverranError: If the job passed its limit and the grace.
            WorkerDiedError: If the worker ended before it answered, or the job or the answer
                could not cross the pipe.
        """
        self._replace_dead_worker()
        if self._state is not _State.IDLE or self._worker is None:
            raise LaneNotReadyError
        self._state = _State.BUSY
        result = await asyncio.shield(
            self._start_task(self._run_job_or_kill_worker(self._worker, job))
        )
        # Raised here and not in the task: a task whose caller left would have its error logged
        # by asyncio, with its text.
        if isinstance(result, Exception):
            raise result
        return result

    async def _run_job_or_kill_worker(
        self, worker: _Worker, job: Job
    ) -> Answer | SolveOverranError | WorkerDiedError:
        asking = asyncio.create_task(asyncio.to_thread(worker.ask, job))
        deadline = deadline_seconds(
            job.request.budget, self._grace_seconds, self._longest_limit_seconds
        )
        done, _ = await asyncio.wait({asking}, timeout=deadline)
        if not done:
            # The kill breaks the pipe, which ends the thread's wait, in sending or receiving.
            worker.kill()
        try:
            answer = await asking
        except Exception as error:  # noqa: BLE001 -- whatever it is, the lane must not stay busy
            # The two sides no longer understand each other, so this worker is done. The error's
            # type alone is logged: its message may quote the problem (NFR-19).
            worker.kill()
            _log.error(
                "Solver worker and its lane could not exchange a job",
                **{"solver.lane": self._name, "error.type": type(error).__qualname__},
            )
            if not self._is_stopped():
                self._start_worker(worker)
            return WorkerDiedError()
        if self._is_stopped():
            return answer if answer is not None else WorkerDiedError()
        if done and answer is not None:
            self._state = _State.IDLE
            return answer
        if done:
            _log.error("Solver worker died during a solve", **{"solver.lane": self._name})
        else:
            _log.warning("Solver worker overran and was killed", **{"solver.lane": self._name})
        self._start_worker(worker)
        return WorkerDiedError() if done else SolveOverranError()

    def _is_stopped(self) -> bool:
        # Asked after an await, when `stop` may have run meanwhile.
        return self._state is _State.STOPPED

    def _replace_dead_worker(self) -> None:
        if self._state is _State.IDLE and self._worker is not None and not self._worker.is_alive():
            _log.error("Solver worker died while idle", **{"solver.lane": self._name})
            self._start_worker(self._worker)

    def _start_worker(self, replaced: _Worker | None) -> None:
        self._state = _State.STARTING
        self._worker = None
        # In a context of its own, so the new worker's lines carry no request's trace ID.
        self._start_task(self._load_worker_until_ready(replaced), contextvars.Context())

    async def _load_worker_until_ready(self, replaced: _Worker | None) -> None:
        # Until one loads: a replacement runs what loaded once, so its failure may well pass, and
        # nothing else would start it again (ADR-199 decision 6).
        while not await self._try_to_load_worker(replaced) and not self._is_stopped():
            replaced = None
            # Waiting on the stop, not sleeping, so a pause never holds up a shutdown.
            with suppress(TimeoutError):
                await asyncio.wait_for(self._stopping.wait(), self._restart_pause_seconds)

    async def _try_to_load_worker(self, replaced: _Worker | None) -> bool:
        fields: dict[str, object] = {"solver.lane": self._name}
        try:
            if replaced is not None:
                await asyncio.to_thread(replaced.kill_and_clean_up)
            worker = await asyncio.to_thread(
                _Worker, self._name, self._target, self._log_format, self._log_level
            )
        except OSError as error:
            # The machine can't start a process; no request's data is in the message.
            _log.error(_COULD_NOT_LOAD, exc_info=error, **fields)
            return False
        self._worker = worker
        if self._is_stopped():
            worker.kill()
            return False
        try:
            loaded = await asyncio.to_thread(worker.wait_until_loaded)
        except Exception as error:  # noqa: BLE001 -- a message it can't read is a failed load too
            loaded = False
            fields["error.type"] = type(error).__qualname__
        if self._is_stopped():
            return False
        if loaded:
            self._state = _State.IDLE
            _log.info("Solver worker ready", **fields)
            return True
        self._worker = None
        await asyncio.to_thread(worker.kill_and_clean_up)
        _log.error(_COULD_NOT_LOAD, **fields)
        return False

    def _start_task[T](
        self, work: Coroutine[Any, Any, T], context: contextvars.Context | None = None
    ) -> asyncio.Task[T]:
        task = asyncio.create_task(work, context=context)
        self._tasks.add(task)
        task.add_done_callback(self._tasks.discard)
        return task


_COULD_NOT_LOAD = "Solver worker could not load; its lane tries again after a pause"


class _Worker:
    """A worker process and this process's end of its pipe.

    The constructor, `wait_until_loaded`, `ask` and `kill_and_clean_up` block; `is_alive` and
    `kill` don't.
    """

    def __init__(
        self, lane: str, target: WorkerTarget, log_format: LogFormat, log_level: LogLevel
    ) -> None:
        context = multiprocessing.get_context("spawn")
        pipe, its_pipe = context.Pipe()
        self._pipe = pipe
        # A daemon, so an HTTP process that exits without stopping the lane still ends it.
        self._process = context.Process(
            target=target,
            args=(its_pipe, log_format, log_level),
            name=f"solver-{lane}",
            daemon=True,
        )
        self._process.start()
        # Only the worker may hold its end: else its death would not close the pipe.
        its_pipe.close()

    def is_alive(self) -> bool:
        return self._process.is_alive()

    def wait_until_loaded(self) -> bool:
        """Waits for the worker to report ready; returns false if it ends first."""
        try:
            return isinstance(self._receive(), Ready)
        except EOFError, OSError:
            return False

    def ask(self, job: Job) -> Answer | None:
        """Sends a job and returns the worker's answer, or None if it ended or was killed first."""
        try:
            self._pipe.send(job)
            answer: Answer = self._receive()
        except EOFError, OSError:
            return None
        return answer

    def _receive(self) -> Any:
        # The pipe alone is not enough: on Windows this process holds a copy of the worker's end
        # until the worker has booted, so a death before that never closes the pipe.
        wait([self._pipe, self._process.sentinel])
        if not self._pipe.poll():
            raise EOFError
        return self._pipe.recv()

    def kill(self) -> None:
        self._process.kill()

    def kill_and_clean_up(self) -> None:
        """Kills the process if it still runs, waits until it is gone, and frees its handles."""
        self._process.kill()
        self._process.join()
        self._process.close()
        self._pipe.close()
