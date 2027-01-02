"""The solver worker: the process that runs a lane's solves, one at a time (ADR-051, ADR-199).

`spawn` imports this module in a fresh process, so it imports no HTTP code, no web framework and no
Pydantic (ADR-131). The solvers load only once the logging is set up, so a warning a solver's
library raises as it loads is written as a log line too.
"""

import signal
from collections.abc import Callable, Sequence

import structlog

from dispatchflow_optimizer.adapters.inbound.logs import (
    LogFormat,
    LogLevel,
    bind_trace_id,
    configure_logging,
)
from dispatchflow_optimizer.adapters.inbound.worker.messages import (
    Answer,
    Defect,
    Finished,
    Job,
    Ready,
    Refused,
    WorkerPipe,
)
from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.application.ports import (
    Solver,
    SolverRegistry,
    UnknownSolverError,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.application.requests import DailyRequest
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.errors import InvalidProblemError

type WorkerTarget = Callable[[WorkerPipe, LogFormat, LogLevel], None]
"""What a worker process runs. It is a module's own function, so `spawn` can import it by name."""

_log = structlog.stdlib.get_logger(__name__)


def solver_worker(connection: WorkerPipe, log_format: LogFormat, log_level: LogLevel) -> None:
    """Runs the product's worker: `serve_jobs` with OR-Tools.

    Args:
        connection: The worker's end of the pipe.
        log_format: The console's format, the HTTP process's own.
        log_level: The lowest level written, the HTTP process's own.
    """
    serve_jobs(connection, log_format, log_level, _load_production_solvers)


def serve_jobs(
    connection: WorkerPipe,
    log_format: LogFormat,
    log_level: LogLevel,
    load_solvers: Callable[[], Sequence[Solver]],
) -> None:
    """Loads the solvers, sends `Ready`, then answers each `Job` until the pipe closes.

    It runs first in its process: it sets up the process's logging, to the console alone, since
    only the HTTP process writes the log file. It ignores Ctrl+C, which a terminal sends to both
    processes: the HTTP process stops the worker, and closing the pipe ends an idle one.

    Args:
        connection: The worker's end of the pipe.
        log_format: The console's format.
        log_level: The lowest level written.
        load_solvers: Imports and builds the solvers a request may name.

    Raises:
        SystemExit: with code 1, if the solvers can't be loaded; the error is logged, and `Ready`
            is never sent.
    """
    signal.signal(signal.SIGINT, signal.SIG_IGN)
    configure_logging(log_format, None, log_level)
    try:
        solve = Solve(SolverRegistry(load_solvers()), MonotonicStopwatch())
    except Exception as error:
        # No request has arrived yet, so the message quotes no one's data.
        _log.error("Solver worker could not load", exc_info=error)
        raise SystemExit(1) from None
    try:
        connection.send(Ready())
        while True:
            job: Job = connection.recv()
            bind_trace_id(job.trace_id)
            connection.send(_run_solve(solve, job.request))
    except EOFError, OSError:
        # The HTTP process closed the pipe or is gone, so there is no one left to answer.
        return


def _run_solve(solve: Solve, request: DailyRequest) -> Answer:
    try:
        return Finished(solve.run(request))
    except (UnknownSolverError, UnsupportedBudgetError, InvalidProblemError) as error:
        return Refused(error)
    except Exception as error:
        # The HTTP process logs it, by this name alone, when it answers the 500.
        return Defect(type(error).__qualname__)


def _load_production_solvers() -> Sequence[Solver]:
    # Imported here, not above: loading OR-Tools must follow the logging's setup.
    from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver

    return [OrToolsSolver()]
