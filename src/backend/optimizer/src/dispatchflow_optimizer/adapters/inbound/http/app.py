"""The FastAPI application that serves the optimization API."""

from collections.abc import Sequence

from fastapi import FastAPI

from dispatchflow_optimizer.adapters.inbound.http.body_limit import BodyLimitMiddleware
from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import daily_request
from dispatchflow_optimizer.adapters.inbound.http.problems import (
    RefusedRequestError,
    UnexpectedError,
    add_problem_handlers,
)
from dispatchflow_optimizer.adapters.inbound.http.responses import solve_outcome
from dispatchflow_optimizer.adapters.inbound.http.settings import LogSettings
from dispatchflow_optimizer.adapters.inbound.http.trace import TraceMiddleware
from dispatchflow_optimizer.adapters.inbound.logs import configure_logging
from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import (
    Solver,
    SolverRegistry,
    UnknownSolverError,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.errors import InvalidProblemError


def create_app(solvers: Sequence[Solver] | None = None) -> FastAPI:
    """Builds the optimizer's HTTP application.

    It configures the process's logging first, from the ``DISPATCHFLOW_LOG_*`` variables, so every
    line the service writes is JSON carrying its request's trace ID (ADR-164).

    `POST /v1/solve` solves in the request's thread for now: #189, which merges with this
    operation, moves the solve into its lane's worker (ADR-051).

    Args:
        solvers: The solvers a request may name; OR-Tools when None. A test passes a fake one
            here until #189's worker takes this seam's place.

    Returns:
        The FastAPI application serving the optimization API.

    Raises:
        pydantic.ValidationError: a ``DISPATCHFLOW_LOG_*`` variable holds a value it can't use.
        OSError: the log file can't be opened.
    """
    settings = LogSettings()
    configure_logging(settings.format, settings.file, settings.level)
    # contracts/optimization-api is the API's description (ADR-006), so the service publishes no
    # generated spec or docs pages of its own.
    app = FastAPI(title="DispatchFlow optimizer", openapi_url=None, docs_url=None, redoc_url=None)
    # The last one added is the outermost, so a refused body is still traced and logged.
    app.add_middleware(BodyLimitMiddleware)
    app.add_middleware(TraceMiddleware)
    add_problem_handlers(app)

    solve = Solve(
        SolverRegistry([OrToolsSolver()] if solvers is None else solvers), MonotonicStopwatch()
    )

    @app.get("/health/liveness")
    def liveness() -> api.Probe:
        return api.Probe(status=api.Status.up)

    # A plain def, so FastAPI runs the solve in its thread pool, off the event loop. An unset
    # optional field stays out of the body: the contract's optional fields are not nullable.
    @app.post("/v1/solve", response_model_exclude_unset=True)
    def solve_day(body: api.DailyRequest) -> api.SolveOutcome:
        # Each refusal names only what its code needs; the error's message may quote the
        # problem, so it stays here (NFR-19).
        try:
            return solve_outcome(solve.run(daily_request(body)))
        except UnknownSolverError as error:
            raise RefusedRequestError("UNKNOWN_SOLVER", {"solver": body.solver}) from error
        except UnsupportedBudgetError as error:
            params = {"solver": body.solver, "budget": body.budget.root.kind}
            raise RefusedRequestError("UNSUPPORTED_BUDGET", params) from error
        except InvalidProblemError as error:
            raise RefusedRequestError("INVALID_PROBLEM", {}) from error
        except Exception as error:
            # Answered inside the app, so the server never logs it with its message (NFR-19).
            raise UnexpectedError(type(error)) from error

    return app
