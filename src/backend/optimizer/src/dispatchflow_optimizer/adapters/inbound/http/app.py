"""The FastAPI application that serves the optimization API."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from typing import assert_never

from fastapi import FastAPI

from dispatchflow_optimizer.adapters.inbound.http.body_limit import BodyLimitMiddleware
from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.adapters.inbound.http.problems import (
    RefusedRequestError,
    UnexpectedError,
    add_problem_handlers,
)
from dispatchflow_optimizer.adapters.inbound.http.responses import to_contract_outcome
from dispatchflow_optimizer.adapters.inbound.http.settings import LogSettings, SolverSettings
from dispatchflow_optimizer.adapters.inbound.http.trace import TraceMiddleware, generate_trace_id
from dispatchflow_optimizer.adapters.inbound.logs import bound_trace_id, configure_logging
from dispatchflow_optimizer.adapters.inbound.worker.lanes import (
    Lane,
    LaneNotReadyError,
    SolveOverranError,
)
from dispatchflow_optimizer.adapters.inbound.worker.messages import (
    Answer,
    Defect,
    Finished,
    Job,
    Refused,
)
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget, solver_worker
from dispatchflow_optimizer.application.ports import UnknownSolverError, UnsupportedBudgetError
from dispatchflow_optimizer.domain.errors import InvalidProblemError

DAILY_LANE = "daily"


def create_app(worker: WorkerTarget = solver_worker) -> FastAPI:
    """Builds the optimizer's HTTP application.

    It configures the process's logging first, from the ``DISPATCHFLOW_LOG_*`` variables. Every
    line is one JSON object, but on a console set to ``console``, and a request's own lines carry
    its trace ID (ADR-164).

    The app's lifespan starts and stops the daily lane's solver worker, so a solve never runs in
    this process (ADR-051). The service answers while the worker loads, and is ready after it.

    Args:
        worker: What a solver worker runs. A test passes one of its own, such as one with fake
            solvers.

    Returns:
        The FastAPI application serving the optimization API.

    Raises:
        pydantic.ValidationError: a ``DISPATCHFLOW_*`` variable holds a value it can't use.
        OSError: the log file can't be opened.
    """
    settings = LogSettings()
    configure_logging(settings.format, settings.file, settings.level)
    solver_settings = SolverSettings()
    lane = Lane(
        DAILY_LANE,
        worker,
        settings.format,
        settings.level,
        grace_seconds=solver_settings.grace_seconds,
        longest_limit_seconds=solver_settings.longest_limit_seconds,
        restart_pause_seconds=solver_settings.restart_pause_seconds,
    )

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        lane.start()
        try:
            yield
        finally:
            await lane.stop()

    # contracts/optimization-api is the API's description (ADR-006), so the service publishes no
    # generated spec or docs pages of its own.
    app = FastAPI(
        title="DispatchFlow optimizer",
        openapi_url=None,
        docs_url=None,
        redoc_url=None,
        lifespan=lifespan,
    )
    # The last one added is the outermost, so a refused body is still traced and logged.
    app.add_middleware(BodyLimitMiddleware)
    app.add_middleware(TraceMiddleware)
    add_problem_handlers(app)

    @app.get("/health/liveness")
    def liveness() -> api.Probe:
        return api.Probe(status="UP")

    # Async, as the solve is: a lane is used only on the event loop.
    @app.get("/health/readiness")
    async def readiness() -> api.Probe:
        if not lane.check_ready_and_replace_dead_worker():
            raise LaneNotReadyError
        return api.Probe(status="UP")

    @app.post("/v1/solve")
    async def solve_day(body: api.DailyRequest) -> api.SolveOutcome:
        try:
            job = Job(to_daily_request(body), bound_trace_id() or generate_trace_id())
            return _require_outcome(await lane.solve(job), body)
        except InvalidProblemError as error:
            raise _to_refused_request_error(error, body) from error
        except RefusedRequestError, UnexpectedError, LaneNotReadyError, SolveOverranError:
            raise
        except Exception as error:
            # Answered inside the app, so the server never logs it with its message (NFR-19).
            raise UnexpectedError(type(error).__qualname__) from error

    return app


def _require_outcome(answer: Answer, body: api.DailyRequest) -> api.SolveOutcome:
    match answer:
        case Finished(outcome):
            return to_contract_outcome(outcome)
        case Refused(error):
            raise _to_refused_request_error(error, body) from error
        case Defect(error_type):
            raise UnexpectedError(error_type)
        case _:
            assert_never(answer)


def _to_refused_request_error(
    error: UnknownSolverError | UnsupportedBudgetError | InvalidProblemError,
    body: api.DailyRequest,
) -> RefusedRequestError:
    # Each refusal names only what its code needs; the error's message may quote the problem, so
    # it stays here (NFR-19).
    match error:
        case UnknownSolverError():
            return RefusedRequestError("UNKNOWN_SOLVER", {"solver": body.solver})
        case UnsupportedBudgetError():
            params = {"solver": body.solver, "budget": body.budget.root.kind}
            return RefusedRequestError("UNSUPPORTED_BUDGET", params)
        case InvalidProblemError():
            return RefusedRequestError("INVALID_PROBLEM", {})
        case _:
            assert_never(error)
