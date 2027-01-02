"""A lane: one worker, one job at a time, killed and replaced past its deadline (ADR-051, ADR-199).

The lane tests run real worker processes, on fake solvers or on targets that load none and
misbehave. A lane that should kill gets a short deadline; any other gets one no test reaches.
"""

import asyncio
import multiprocessing
from collections.abc import AsyncIterator, Callable, Mapping, Sequence
from contextlib import asynccontextmanager
from multiprocessing.context import SpawnProcess
from pathlib import Path

import pytest
from structlog.testing import capture_logs

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel
from dispatchflow_optimizer.adapters.inbound.worker.lanes import (
    Lane,
    LaneNotReadyError,
    SolveOverranError,
    WorkerDiedError,
    deadline_seconds,
)
from dispatchflow_optimizer.adapters.inbound.worker.messages import Finished, Job
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SolutionLimit,
    TimeLimit,
)
from tests.adapters.inbound.http.solve_bodies import daily_body
from tests.adapters.inbound.worker.targets import (
    CRASHING,
    FAILING_LOAD,
    HANGING,
    LOADS_FOLDER,
    PERSONAL,
    TRACED,
    fake_solvers_worker,
    never_loaded_worker,
    never_reading_worker,
    unloadable_worker,
    unreadable_answer_worker,
    worker_ending_once_ready,
    worker_failing_one_load,
)

PATIENCE_SECONDS = 60
NEVER = 3_600.0
SOON = 0.05
COULD_NOT_LOAD = "Solver worker could not load; its lane tries again after a pause"
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"


def job(solver: str, **day: object) -> Job:
    body = daily_body(solver=solver, **day)  # type: ignore[arg-type]
    return Job(to_daily_request(api.DailyRequest.model_validate(body)), TRACE_ID)


@asynccontextmanager
async def lane_of(
    target: WorkerTarget,
    *,
    grace: float = NEVER,
    longest: float = NEVER,
    pause: float = NEVER,
) -> AsyncIterator[Lane]:
    lane = Lane(
        "daily",
        target,
        LogFormat.JSON,
        LogLevel.INFO,
        grace_seconds=grace,
        longest_limit_seconds=longest,
        restart_pause_seconds=pause,
    )
    lane.start()
    try:
        async with asyncio.timeout(PATIENCE_SECONDS):
            yield lane
    finally:
        await lane.stop()
        assert multiprocessing.active_children() == []


async def wait_until(condition: Callable[[], bool]) -> None:
    # Yields to the loop without a delay; the lane's timeout bounds the wait.
    while not condition():
        await asyncio.sleep(0)


def test_given_a_time_limit_when_the_deadline_is_computed_then_its_limit_plus_the_grace() -> None:
    assert deadline_seconds(TimeLimit(45.0), grace_seconds=30.0, longest_limit_seconds=60.0) == 75.0


@pytest.mark.parametrize("budget", [SolutionLimit(1), IterationLimit(1)])
def test_given_a_solution_or_iteration_limit_when_the_deadline_is_computed_then_the_longest_limit_plus_the_grace(  # noqa: E501 -- the case in full
    budget: Budget,
) -> None:
    assert deadline_seconds(budget, grace_seconds=30.0, longest_limit_seconds=60.0) == 90.0


def test_given_a_loaded_lane_when_jobs_are_sent_in_turn_then_one_worker_answers_them_all() -> None:
    async def scenario() -> None:
        async with lane_of(fake_solvers_worker) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (worker,) = multiprocessing.active_children()

            assert isinstance(await lane.solve(job(TRACED)), Finished)
            assert isinstance(await lane.solve(job(TRACED)), Finished)
            assert [child.pid for child in multiprocessing.active_children()] == [worker.pid]

    asyncio.run(scenario())


def test_given_a_worker_still_loading_when_a_job_is_sent_then_the_lane_is_not_ready() -> None:
    async def scenario() -> None:
        async with lane_of(never_loaded_worker) as lane:
            await wait_until(lambda: multiprocessing.active_children() != [])

            assert not lane.check_ready_and_replace_dead_worker()
            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))

    asyncio.run(scenario())


def test_given_a_worker_that_dies_as_it_boots_when_awaited_then_the_lane_gives_up_on_it() -> None:
    # On Windows this process holds a copy of the worker's end of the pipe until the worker has
    # booted, so the pipe alone never tells of this death.
    async def scenario() -> None:
        async with lane_of(never_loaded_worker) as lane:
            await wait_until(lambda: multiprocessing.active_children() != [])
            for worker in multiprocessing.active_children():
                worker.kill()

            await wait_until(lambda: COULD_NOT_LOAD in errors_in(logged))
            assert not lane.check_ready_and_replace_dead_worker()

    with capture_logs() as logged:
        asyncio.run(scenario())


def test_given_a_job_running_when_a_second_is_sent_then_it_is_refused_and_the_lane_stays_ready() -> (  # noqa: E501 -- the case in full
    None
):
    async def scenario() -> None:
        async with lane_of(fake_solvers_worker) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            first = asyncio.create_task(lane.solve(job(HANGING)))
            await asyncio.sleep(0)

            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))
            assert lane.check_ready_and_replace_dead_worker()
            await lane.stop()
            with pytest.raises(WorkerDiedError):
                await first

    asyncio.run(scenario())


@pytest.mark.parametrize(
    ("budget", "grace", "longest"),
    [
        pytest.param({"kind": "TIME_LIMIT", "seconds": 1}, SOON, NEVER, id="time limit"),
        pytest.param({"kind": "SOLUTION_LIMIT", "solutions": 1}, SOON, SOON, id="solution limit"),
        pytest.param(
            {"kind": "ITERATION_LIMIT", "iterations": 1}, SOON, SOON, id="iteration limit"
        ),
    ],
)
def test_given_a_job_past_its_deadline_when_it_passes_then_it_overran_and_a_new_worker_takes_the_next(  # noqa: E501 -- the case in full
    budget: dict[str, object], grace: float, longest: float
) -> None:
    async def scenario() -> None:
        async with lane_of(fake_solvers_worker, grace=grace, longest=longest) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (stuck,) = [child.pid for child in multiprocessing.active_children()]

            with pytest.raises(SolveOverranError):
                await lane.solve(job(HANGING, budget=budget))
            # The new worker is still starting.
            assert not lane.check_ready_and_replace_dead_worker()
            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))

            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (fresh,) = [child.pid for child in multiprocessing.active_children()]
            assert fresh != stuck
            # A minute, which this job never needs: the lane's own limit may be milliseconds.
            unhurried = job(TRACED, budget={"kind": "TIME_LIMIT", "seconds": 60})
            assert isinstance(await lane.solve(unhurried), Finished)

    with capture_logs() as lines:
        asyncio.run(scenario())
    assert [line["event"] for line in lines if line["log_level"] == "warning"] == [
        "Solver worker overran and was killed"
    ]


def test_given_a_worker_that_never_reads_a_large_job_when_the_deadline_passes_then_it_overran() -> (
    None
):
    # The job is larger than a pipe holds, so sending it blocks: the deadline covers that too.
    side = 256
    table = [[0 if row == column else 600 for column in range(side)] for row in range(side)]

    async def scenario() -> None:
        async with lane_of(never_reading_worker, grace=SOON, longest=SOON) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())

            with pytest.raises(SolveOverranError):
                await lane.solve(job(TRACED, durations=table, distances=table))

    asyncio.run(scenario())


def test_given_a_worker_that_crashes_in_a_job_when_it_dies_then_the_call_ends_at_once_and_a_new_worker_answers() -> (  # noqa: E501 -- the case in full
    None
):
    async def scenario() -> None:
        # No deadline is near, so only the worker's death can end the call.
        async with lane_of(fake_solvers_worker) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())

            with pytest.raises(WorkerDiedError):
                await lane.solve(job(CRASHING))

            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            assert isinstance(await lane.solve(job(TRACED)), Finished)

    asyncio.run(scenario())


def test_given_an_answer_that_cannot_be_read_when_it_arrives_then_the_worker_is_replaced() -> None:
    async def scenario() -> None:
        async with lane_of(unreadable_answer_worker) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (drifted,) = [child.pid for child in multiprocessing.active_children()]

            with pytest.raises(WorkerDiedError):
                await lane.solve(job(TRACED))

            assert not lane.check_ready_and_replace_dead_worker()
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (fresh,) = [child.pid for child in multiprocessing.active_children()]
            assert fresh != drifted

    with capture_logs() as lines:
        asyncio.run(scenario())
    (failed,) = [line for line in lines if line["log_level"] == "error"]
    assert failed["error.type"] == "ValueError"
    # NFR-19: the error's message may quote the problem.
    assert PERSONAL not in str(lines)


def test_given_a_caller_that_leaves_when_its_job_hangs_then_the_lane_is_busy_until_it_is_replaced() -> (  # noqa: E501 -- the case in full
    None
):
    async def scenario() -> None:
        async with lane_of(fake_solvers_worker, grace=SOON, longest=SOON) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (stuck,) = [child.pid for child in multiprocessing.active_children()]
            caller = asyncio.create_task(lane.solve(job(HANGING)))
            await asyncio.sleep(0)
            caller.cancel()
            with pytest.raises(asyncio.CancelledError):
                await caller

            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))
            # The deadline still holds with nobody waiting for the answer. The lane is ready until
            # it begins to replace the worker, so only a ready after that means the new one.
            await wait_until(lambda: not lane.check_ready_and_replace_dead_worker())
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            (replacement,) = [child.pid for child in multiprocessing.active_children()]
            assert replacement != stuck

    asyncio.run(scenario())


def errors_in(lines: Sequence[Mapping[str, object]]) -> list[object]:
    return [line["event"] for line in lines if line["log_level"] == "error"]


def test_given_a_worker_that_cannot_load_when_stopped_in_the_pause_then_it_stops_at_once() -> None:
    async def scenario() -> None:
        # The pause never ends by itself, so only the stop can end it.
        async with lane_of(unloadable_worker, pause=NEVER) as lane:
            await wait_until(lambda: errors_in(lines) != [])

            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))
            assert not lane.check_ready_and_replace_dead_worker()
            assert multiprocessing.active_children() == []
            async with asyncio.timeout(PATIENCE_SECONDS):
                await lane.stop()

    with capture_logs() as lines:
        asyncio.run(scenario())
    assert errors_in(lines) == [COULD_NOT_LOAD]


@pytest.mark.parametrize("failing", [1, 2], ids=["its first", "a replacement's"])
def test_given_a_worker_that_fails_one_load_when_the_pause_ends_then_the_next_takes_a_job(
    failing: int, tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv(LOADS_FOLDER, str(tmp_path))
    monkeypatch.setenv(FAILING_LOAD, str(failing))

    async def scenario() -> None:
        async with lane_of(worker_failing_one_load, pause=SOON) as lane:
            for _ in range(failing - 1):
                await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
                with pytest.raises(WorkerDiedError):
                    await lane.solve(job(CRASHING))
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())
            assert isinstance(await lane.solve(job(TRACED)), Finished)

    with capture_logs() as lines:
        asyncio.run(scenario())
    assert errors_in(lines).count(COULD_NOT_LOAD) == 1


def test_given_a_machine_that_cannot_start_a_process_when_the_pause_ends_then_the_lane_tries_again(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    start = SpawnProcess.start

    def fail_once_out_of_memory(process: SpawnProcess) -> None:
        monkeypatch.setattr(SpawnProcess, "start", start)
        raise OSError("not enough memory")

    monkeypatch.setattr(SpawnProcess, "start", fail_once_out_of_memory)

    async def scenario() -> None:
        async with lane_of(fake_solvers_worker, pause=SOON) as lane:
            await wait_until(lambda: lane.check_ready_and_replace_dead_worker())

    with capture_logs() as lines:
        asyncio.run(scenario())
    assert errors_in(lines) == [COULD_NOT_LOAD]


def test_given_a_worker_that_ended_while_idle_when_a_job_is_sent_then_lane_not_ready_and_it_is_replaced() -> (  # noqa: E501 -- the case in full
    None
):
    async def scenario() -> None:
        def count_loads() -> int:
            return [line["event"] for line in lines].count("Solver worker ready")

        async with lane_of(worker_ending_once_ready) as lane:
            # Asking the lane whether it is ready would replace the worker, so the log tells.
            await wait_until(lambda: count_loads() == 1 and multiprocessing.active_children() == [])

            with pytest.raises(LaneNotReadyError):
                await lane.solve(job(TRACED))

            await wait_until(lambda: count_loads() == 2)

    with capture_logs() as lines:
        asyncio.run(scenario())


def test_given_a_worker_that_ended_while_idle_when_readiness_is_asked_then_it_is_replaced() -> None:
    async def scenario() -> None:
        async with lane_of(worker_ending_once_ready) as lane:
            with capture_logs() as lines:

                def loaded_twice() -> bool:
                    # Only being asked makes the lane look at its idle worker.
                    _ = lane.check_ready_and_replace_dead_worker()
                    return [line["event"] for line in lines].count("Solver worker ready") >= 2

                await wait_until(loaded_twice)

    asyncio.run(scenario())
