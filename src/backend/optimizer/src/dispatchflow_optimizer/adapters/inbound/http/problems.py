"""Every error the service answers, as the contract's `Problem` (RFC 9457, ADR-043, ADR-073).

`type` is always about:blank, so `title` is the status's own phrase, and `code` names the problem
(#156's review, items 16 and 19). `params` carry only what the code needs, such as an unknown
solver's name, and never the problem's contents: locations are customers' places (NFR-19). So a
refusal never sends its error's message, and an unexpected error is logged by its type alone.

A handler for an error class runs inside the trace middleware, which logs the answer's status.
A handler for `Exception` would run in Starlette's outermost layer instead, which re-raises after
answering, so the server would log the error again with its message. So a route turns any other
error into `UnexpectedError`, and the outermost catch-all is only for an error outside a route.
"""

from collections.abc import Mapping
from http import HTTPStatus
from typing import Final

import pydantic
import structlog
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException

from dispatchflow_optimizer.adapters.inbound.http.responses import NotWholeError
from dispatchflow_optimizer.adapters.inbound.http.trace import fresh_trace_id
from dispatchflow_optimizer.adapters.inbound.logs import bound_trace_id
from dispatchflow_optimizer.domain.solution import InvalidSolutionError

PROBLEM_JSON: Final = "application/problem+json"
UNEXPECTED_ERROR: Final = "UNEXPECTED_ERROR"

_log = structlog.stdlib.get_logger(__name__)


class RefusedRequestError(Exception):
    """A well-formed request the service refuses, answered 422 with its code (ADR-121, P16).

    The route raises it from the use case's own error, adding the params the code needs, which
    the use case's error doesn't carry.

    Attributes:
        code: The contract's code, such as `UNKNOWN_SOLVER`.
        params: The values the code needs; never the problem's contents.
    """

    def __init__(self, code: str, params: Mapping[str, object]) -> None:
        """Holds the code and its params.

        Args:
            code: The contract's code.
            params: The values the code needs.
        """
        super().__init__(code)
        self.code = code
        self.params = dict(params)


class UnexpectedError(Exception):
    """An error a route did not expect, raised from it so a handler inside the app answers it.

    Attributes:
        cause: The error's type, the one thing logged about it.
    """

    def __init__(self, cause: type[BaseException]) -> None:
        """Holds the unexpected error's type.

        Args:
            cause: The type of the error the route caught.
        """
        super().__init__(cause.__qualname__)
        self.cause = cause


def problem_response(
    status: HTTPStatus,
    code: str,
    params: Mapping[str, object] | None = None,
    headers: Mapping[str, str] | None = None,
) -> JSONResponse:
    """Answers a Problem with the request's trace ID.

    Args:
        status: The answer's status.
        code: The contract's code.
        params: The values the code needs; empty when None.
        headers: Headers the status needs, such as a 405's `Allow`.

    Returns:
        The `application/problem+json` answer.
    """
    body = {
        "type": "about:blank",
        "title": status.phrase,
        "status": status.value,
        "code": code,
        "params": dict(params or {}),
        # Outside a request nothing is bound; the answer still needs an ID to report.
        "traceId": bound_trace_id() or fresh_trace_id(),
    }
    return JSONResponse(body, status_code=status, headers=headers, media_type=PROBLEM_JSON)


def add_problem_handlers(app: FastAPI) -> None:
    """Answers every error the app can raise as a Problem.

    Args:
        app: The application to register the handlers on.
    """
    app.add_exception_handler(RefusedRequestError, _refused)
    app.add_exception_handler(HTTPException, _http)
    # Our own defects: a solution of the wrong shape, a time that isn't whole, an answer that
    # breaks the contract. Each is handled inside the trace middleware.
    for defect in (InvalidSolutionError, NotWholeError, pydantic.ValidationError, UnexpectedError):
        app.add_exception_handler(defect, _unexpected)
    app.add_exception_handler(Exception, _unexpected)


async def _refused(request: Request, error: Exception) -> JSONResponse:
    if not isinstance(error, RefusedRequestError):
        raise TypeError(f"the refusal handler got a {type(error).__name__}") from error
    return problem_response(HTTPStatus.UNPROCESSABLE_CONTENT, error.code, error.params)


async def _http(request: Request, error: Exception) -> JSONResponse:
    if not isinstance(error, HTTPException):
        raise TypeError(f"the HTTP handler got a {type(error).__name__}") from error
    status = HTTPStatus(error.status_code)
    # The core's codes for the same statuses: NOT_FOUND, METHOD_NOT_ALLOWED.
    return problem_response(status, status.name, headers=error.headers)


async def _unexpected(request: Request, error: Exception) -> JSONResponse:
    # The type alone, with no exc_info: its message and stack trace may quote the problem or the
    # solution (NFR-19, ADR-165), and the type and the trace ID find the request.
    cause = error.cause if isinstance(error, UnexpectedError) else type(error)
    _log.error("Request failed unexpectedly", **{"error.type": cause.__qualname__})
    return problem_response(HTTPStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR)
