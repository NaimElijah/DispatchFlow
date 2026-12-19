"""Worker targets that run fake solvers. `spawn` imports a target by name, so each is a function."""

import os
import signal
import threading
from collections.abc import Sequence

from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel, bound_trace_id
from dispatchflow_optimizer.adapters.inbound.worker.messages import Ready, WorkerPipe
from dispatchflow_optimizer.adapters.inbound.worker.target import serve_jobs
from dispatchflow_optimizer.application.ports import SearchFailedError, SearchFailure, Solver
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Solution
from tests.application.fakes import FakeSolver, raising

BROKEN = "broken"
TRACED = "traced"
INTERRUPTED = "interrupted"
HANGING = "hanging"
CRASHING = "crashing"
PERSONAL = "customer at 31.25, 34.79"


def _failing_with_the_trace_id(problem: Problem) -> Solution:
    # The failure's message is the one text a worker sends back, so it carries what was bound.
    raise SearchFailedError(SearchFailure.SOLVER_FAILED, str(bound_trace_id()))


def _interrupted(problem: Problem) -> Solution:
    signal.raise_signal(signal.SIGINT)
    raise SearchFailedError(SearchFailure.SOLVER_FAILED, "still running")


def _hanging(problem: Problem) -> Solution:
    _wait_for_ever()
    raise AssertionError("nobody sets the event")


def _crashing(problem: Problem) -> Solution:
    # As a native library that aborts: no exception, no answer.
    os._exit(3)


def _wait_for_ever() -> None:
    threading.Event().wait()


def _fakes() -> Sequence[Solver]:
    return [
        FakeSolver(raising(RuntimeError(PERSONAL)), name=BROKEN),
        FakeSolver(_failing_with_the_trace_id, name=TRACED),
        FakeSolver(_interrupted, name=INTERRUPTED),
        FakeSolver(_hanging, name=HANGING),
        FakeSolver(_crashing, name=CRASHING),
    ]


def _unloadable() -> Sequence[Solver]:
    raise ImportError("a solver's library is missing")


def fake_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    serve_jobs(connection, log_format, log_level, _fakes)


def unloadable_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    serve_jobs(connection, log_format, log_level, _unloadable)


def loading_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Never finishes loading."""
    _wait_for_ever()


def deaf_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Reports ready, then never reads its pipe."""
    connection.send(Ready())
    _wait_for_ever()


def leaving_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Reports ready, then ends while it is idle."""
    connection.send(Ready())
