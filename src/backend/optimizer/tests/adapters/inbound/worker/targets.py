"""Worker targets for the tests, with fake solvers, OR-Tools or none.

`spawn` imports a target by name, so each is a function.
"""

import os
import signal
import sys
import threading
import warnings
from collections.abc import Callable, Sequence
from pathlib import Path

from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel, bound_trace_id
from dispatchflow_optimizer.adapters.inbound.worker.messages import Finished, Ready, WorkerPipe
from dispatchflow_optimizer.adapters.inbound.worker.target import serve_jobs
from dispatchflow_optimizer.application.ports import (
    Budget,
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
    Solver,
    TimeLimit,
)
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution
from tests.application.fakes import FAKE, FakeSolver, raising, serving

BROKEN = "broken"
TRACED = "traced"
INTERRUPTED = "interrupted"
HANGING = "hanging"
CRASHING = "crashing"
OVERLOADING = "overloading"
DROPPING = "dropping"
IDLING = "idling"
FINDING_NOTHING = "finding_nothing"
PAST_THE_PROBLEM = "past_the_problem"
NOTHING_FOUND = "the search found no solution within its budget."
PERSONAL = "customer at 31.25, 34.79"
CONSOLE_FILE = "DISPATCHFLOW_TEST_CONSOLE_FILE"
"""Where `warning_worker` writes: another process's console is out of a test's reach."""
LOADS_FOLDER = "DISPATCHFLOW_TEST_LOADS_FOLDER"
"""Where `worker_failing_one_load` counts its loads. Each is a new process, so it uses files."""
FAILING_LOAD = "DISPATCHFLOW_TEST_FAILING_LOAD"
"""Which of its loads `worker_failing_one_load` fails, counted from 1."""


def _failing_with_the_trace_id(problem: Problem) -> Solution:
    # The failure's message is free text that a worker sends back, so it carries what was bound.
    raise SearchFailedError(SearchFailure.SOLVER_FAILED, str(bound_trace_id()))


def _interrupting_itself(problem: Problem) -> Solution:
    signal.raise_signal(signal.SIGINT)
    raise SearchFailedError(SearchFailure.SOLVER_FAILED, "still running")


def _hanging(problem: Problem) -> Solution:
    _wait_for_ever()
    raise AssertionError("nobody sets the event")


def _crashing(problem: Problem) -> Solution:
    # As a native library that aborts: no exception, no answer.
    os._exit(3)


def _leaving_second_vehicle_empty(problem: Problem) -> Solution:
    """Returns the order on the first vehicle, and an empty route on the second."""
    busy, idle = (
        Route(vehicle=vehicle, driver=vehicle, start=0, end=0, stops=stops)
        for vehicle, stops in ((0, (0,)), (1, ()))
    )
    return Solution(routes=(busy, idle), dropped=frozenset())


def _wait_for_ever() -> None:
    threading.Event().wait()


def _fake_solvers() -> Sequence[Solver]:
    return [
        FakeSolver(raising(RuntimeError(PERSONAL)), name=BROKEN),
        FakeSolver(_failing_with_the_trace_id, name=TRACED),
        FakeSolver(_interrupting_itself, name=INTERRUPTED),
        FakeSolver(_hanging, name=HANGING),
        FakeSolver(_crashing, name=CRASHING),
        FakeSolver(serving(0), name=FAKE),
        FakeSolver(serving(0, 1), name=OVERLOADING),
        FakeSolver(serving(0, dropped=frozenset({1})), name=DROPPING),
        FakeSolver(_leaving_second_vehicle_empty, name=IDLING),
        FakeSolver(
            raising(SearchFailedError(SearchFailure.NO_SOLUTION_WITHIN_BUDGET, NOTHING_FOUND)),
            name=FINDING_NOTHING,
        ),
        FakeSolver(serving(9), name=PAST_THE_PROBLEM),
    ]


def _every_solver() -> Sequence[Solver]:
    from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver

    return [OrToolsSolver(), *_fake_solvers()]


def _product_solver_without_the_clock() -> Sequence[Solver]:
    from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver

    class ClocklessOrTools(OrToolsSolver):
        def solve(
            self, problem: Problem, start: Solution | None, budget: Budget, seed: int
        ) -> SearchResult:
            # A time limit alone is replaced, so a budget the product refuses is refused here too.
            clockless = SolutionLimit(10) if isinstance(budget, TimeLimit) else budget
            return super().solve(problem, start, clockless, seed)

    return [ClocklessOrTools()]


def _fail_to_load() -> Sequence[Solver]:
    raise ImportError("a solver's library is missing")


def _fail_one_load() -> Sequence[Solver]:
    folder = Path(os.environ[LOADS_FOLDER])
    load = len(list(folder.iterdir())) + 1
    (folder / str(load)).touch()
    if load == int(os.environ[FAILING_LOAD]):
        raise ImportError("a library that will be there next time")
    return _fake_solvers()


def _load_with_a_warning() -> Sequence[Solver]:
    warnings.warn("a library is out of date", stacklevel=1)
    return _fake_solvers()


def warning_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Warns as its solvers load, and writes its console to a file the test can read."""
    with Path(os.environ[CONSOLE_FILE]).open("w", encoding="utf-8") as console:
        sys.stdout = console
        serve_jobs(connection, log_format, log_level, _load_with_a_warning)


def worker_failing_one_load(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    """Fails one of its loads, and no other."""
    serve_jobs(connection, log_format, log_level, _fail_one_load)


def fake_solvers_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    serve_jobs(connection, log_format, log_level, _fake_solvers)


def every_solver_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Runs the product's solver and every fake, so one worker serves a whole file of tests."""
    serve_jobs(connection, log_format, log_level, _every_solver)


def worker_without_time_limits(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    """Runs the product's solver, searching for ten solutions where a request sets a time limit.

    A test can then post such a request as it stands, and never wait on the clock.
    """
    serve_jobs(connection, log_format, log_level, _product_solver_without_the_clock)


def unloadable_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    serve_jobs(connection, log_format, log_level, _fail_to_load)


def never_loaded_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Never finishes loading."""
    _wait_for_ever()


def never_reading_worker(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    """Reports ready, then never reads its pipe."""
    connection.send(Ready())
    _wait_for_ever()


def worker_ending_once_ready(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    """Reports ready, then ends while it is idle."""
    connection.send(Ready())


class _Unreadable:
    """An answer the worker can pickle and this process can't rebuild."""

    def __reduce__(self) -> tuple[Callable[[], object], tuple[()]]:
        return _refuse_to_rebuild, ()


def _refuse_to_rebuild() -> object:
    raise ValueError(PERSONAL)


def unreadable_answer_worker(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    connection.send(Ready())
    connection.recv()
    connection.send(_Unreadable())
    _wait_for_ever()


def wrong_outcome_worker(
    connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel
) -> None:
    """Answers with an outcome that is none, so the HTTP process fails on it."""
    connection.send(Ready())
    connection.recv()
    connection.send(Finished(PERSONAL))  # type: ignore[arg-type]
    _wait_for_ever()
