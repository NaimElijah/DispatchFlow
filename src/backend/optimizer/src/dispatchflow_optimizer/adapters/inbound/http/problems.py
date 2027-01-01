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

import re
from collections.abc import Iterable, Mapping, Sequence
from http import HTTPStatus
from typing import Any, Final

import structlog
from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException

from dispatchflow_optimizer.adapters.inbound.http.trace import generate_trace_id
from dispatchflow_optimizer.adapters.inbound.logs import bound_trace_id
from dispatchflow_optimizer.adapters.inbound.worker.lanes import (
    LaneNotReadyError,
    SolveOverranError,
)

PROBLEM_JSON: Final = "application/problem+json"
UNEXPECTED_ERROR: Final = "UNEXPECTED_ERROR"
INVALID_REQUEST: Final = "INVALID_REQUEST"
BODY_TOO_LARGE: Final = "BODY_TOO_LARGE"
LANE_NOT_READY: Final = "LANE_NOT_READY"
SOLVE_TIMEOUT: Final = "SOLVE_TIMEOUT"

MAX_ITEMS: Final = 100
"""A 400 names at most this many failing items (the contract's `errors.maxItems`)."""

MAX_POINTER: Final = 128
"""An item's pointer is cut to its deepest ancestor within this many characters (the contract)."""

ITEM_CODES: Final[Mapping[str, str]] = {
    "missing": "REQUIRED",
    "extra_forbidden": "UNKNOWN_PROPERTY",
    "greater_than": "TOO_SMALL",
    "greater_than_equal": "TOO_SMALL",
    "less_than": "TOO_LARGE",
    "less_than_equal": "TOO_LARGE",
    "too_short": "WRONG_SIZE",
    "too_long": "WRONG_SIZE",
    "string_pattern_mismatch": "WRONG_FORMAT",
    "json_invalid": "UNREADABLE_BODY",
    "model_attributes_type": "WRONG_TYPE",
}
"""Pydantic's error types as the core's item codes, so both services name a failure alike. A
type ending in `_type` or `_parsing` is `WRONG_TYPE`, and any other `INVALID_VALUE`."""

BOUNDS: Final[Mapping[str, str]] = {
    "gt": "value",
    "ge": "value",
    "lt": "value",
    "le": "value",
    "min_length": "min",
    "max_length": "max",
}
"""The bounds a failure's context may give, each under the name the core sends it by, Bean
Validation's. They are the contract's own; the refused value and a list's length never go out."""

_TAG: Final = re.compile(r"^[A-Z][A-Z0-9]*(_[A-Z0-9]+)*$")
# Pydantic puts a discriminated union's tag, such as TO_VEHICLE, in the location; the body has
# no such key, and the contract's keys are camelCase, so an upper-case step is a tag.
_BODY: Final = "body"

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
        cause: The name of the error's type, the one thing logged about it.
    """

    def __init__(self, cause: str) -> None:
        """Holds the name of the unexpected error's type.

        Args:
            cause: The name of the error's type, raised here or in the solver worker.
        """
        super().__init__(cause)
        self.cause = cause


def problem_response(
    status: HTTPStatus,
    code: str,
    params: Mapping[str, object] | None = None,
    headers: Mapping[str, str] | None = None,
    errors: Sequence[Mapping[str, object]] | None = None,
) -> JSONResponse:
    """Answers a Problem with the request's trace ID.

    Args:
        status: The answer's status.
        code: The contract's code.
        params: The values the code needs; empty when None.
        headers: Headers the status needs, such as a 405's `Allow`.
        errors: A 400's failing items; the member is left out when None.

    Returns:
        The `application/problem+json` answer.
    """
    body: dict[str, object] = {
        "type": "about:blank",
        "title": status.phrase,
        "status": status.value,
        "code": code,
        "params": dict(params or {}),
        # Outside a request nothing is bound; the answer still needs an ID to report.
        "traceId": bound_trace_id() or generate_trace_id(),
    }
    if errors is not None:
        body["errors"] = list(errors)
    return JSONResponse(body, status_code=status, headers=headers, media_type=PROBLEM_JSON)


def add_problem_handlers(app: FastAPI) -> None:
    """Answers every error the app can raise as a Problem.

    Args:
        app: The application to register the handlers on.
    """
    app.add_exception_handler(RequestValidationError, _answer_invalid_request)
    app.add_exception_handler(RefusedRequestError, _answer_refused_request)
    app.add_exception_handler(HTTPException, _answer_http_error)
    app.add_exception_handler(LaneNotReadyError, _answer_lane_not_ready)
    app.add_exception_handler(SolveOverranError, _answer_solve_timeout)
    app.add_exception_handler(UnexpectedError, _log_and_answer_unexpected_error)
    app.add_exception_handler(Exception, _log_and_answer_unexpected_error)


async def _answer_invalid_request(request: Request, error: Exception) -> JSONResponse:
    if not isinstance(error, RequestValidationError):
        raise TypeError(f"the 400 handler got a {type(error).__name__}") from error
    # FastAPI answers 422 with its own shape; the contract's is a 400 naming each failing item
    # by where it failed and never its value (#156's review, item 16).
    # This runs on the event loop, so it stops at the cap: a small body can hold thousands.
    found: list[dict[str, Any]] = []
    seen: set[tuple[object, ...]] = set()
    for failure in error.errors():
        item = _to_failing_item(failure)
        key = (item["code"], item["pointer"], *item.get("params", {}).items())
        if key in seen:
            continue
        seen.add(key)
        found.append(item)
        if len(found) == MAX_ITEMS:
            break
    return problem_response(HTTPStatus.BAD_REQUEST, INVALID_REQUEST, errors=found)


def _to_failing_item(failure: Mapping[str, Any]) -> dict[str, Any]:
    kind = str(failure["type"])
    code = ITEM_CODES.get(kind) or (
        "WRONG_TYPE" if kind.endswith(("_type", "_parsing")) else "INVALID_VALUE"
    )
    # Invalid JSON is located by a character's position, which is no key of the body.
    steps = [] if code == "UNREADABLE_BODY" else _to_pointer_steps(failure["loc"])
    if code == "UNKNOWN_PROPERTY":
        # Its last step is the sender's own key, which is no tag however it is written.
        steps = [*_to_pointer_steps(failure["loc"][:-1]), str(failure["loc"][-1])]
    if code == "REQUIRED" and not steps:
        # No body at all, which the core can't read either.
        code = "UNREADABLE_BODY"
    item: dict[str, Any] = {"code": code, "pointer": _to_json_pointer(steps)}
    context = failure.get("ctx") or {}
    bounds = {name: context[bound] for bound, name in BOUNDS.items() if bound in context}
    if bounds:
        item["params"] = bounds
    return item


def _to_pointer_steps(location: Sequence[str | int]) -> list[str]:
    inside = location[1:] if location and location[0] == _BODY else location
    return [str(step) for step in inside if not (isinstance(step, str) and _TAG.fullmatch(step))]


def _to_json_pointer(steps: Iterable[str]) -> str:
    pointer = ""
    for step in steps:
        longer = pointer + "/" + step.replace("~", "~0").replace("/", "~1")
        if len(longer) > MAX_POINTER:
            break
        pointer = longer
    return pointer


async def _answer_refused_request(request: Request, error: Exception) -> JSONResponse:
    if not isinstance(error, RefusedRequestError):
        raise TypeError(f"the refusal handler got a {type(error).__name__}") from error
    return problem_response(HTTPStatus.UNPROCESSABLE_CONTENT, error.code, error.params)


async def _answer_lane_not_ready(request: Request, error: Exception) -> JSONResponse:
    return problem_response(HTTPStatus.SERVICE_UNAVAILABLE, LANE_NOT_READY)


async def _answer_solve_timeout(request: Request, error: Exception) -> JSONResponse:
    return problem_response(HTTPStatus.GATEWAY_TIMEOUT, SOLVE_TIMEOUT)


async def _answer_http_error(request: Request, error: Exception) -> JSONResponse:
    if not isinstance(error, HTTPException):
        raise TypeError(f"the HTTP handler got a {type(error).__name__}") from error
    status = HTTPStatus(error.status_code)
    if status is HTTPStatus.BAD_REQUEST:
        # FastAPI's own, for a body its parser gives up on, such as one nested too deeply.
        unreadable = {"code": "UNREADABLE_BODY", "pointer": ""}
        return problem_response(status, INVALID_REQUEST, errors=[unreadable])
    # The core's codes for the same statuses: NOT_FOUND, METHOD_NOT_ALLOWED and BODY_TOO_LARGE.
    code = BODY_TOO_LARGE if status is HTTPStatus.CONTENT_TOO_LARGE else status.name
    return problem_response(status, code, headers=error.headers)


async def _log_and_answer_unexpected_error(request: Request, error: Exception) -> JSONResponse:
    # The type alone, with no exc_info: its message and stack trace may quote the problem or the
    # solution (NFR-19, ADR-165), and the type and the trace ID find the request.
    cause = error.cause if isinstance(error, UnexpectedError) else type(error).__qualname__
    _log.error("Request failed unexpectedly", **{"error.type": cause})
    return problem_response(HTTPStatus.INTERNAL_SERVER_ERROR, UNEXPECTED_ERROR)
