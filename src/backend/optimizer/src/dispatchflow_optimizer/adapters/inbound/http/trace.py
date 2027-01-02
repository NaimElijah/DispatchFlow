"""Gives each request its trace ID and writes one line when it has been answered (ADR-164).

The trace ID is the trace-id of a valid W3C ``traceparent``, read by the core's own rules
(``Traceparent.java``), or a fresh one. The header itself is never logged, since a client can send
any text in it, and neither is a request's body, its path, its query string, a method HTTP doesn't
define or the client's address. A health probe's line is at DEBUG.
"""

import logging
import re
import secrets
from collections.abc import Sequence
from time import perf_counter_ns

import structlog
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from dispatchflow_optimizer.adapters.inbound.logs import bind_trace_id

_TRACEPARENT = b"traceparent"
# Version 00's layout: version, trace-id, parent-id and flags, in lower-case hex.
_VERSION_00_LAYOUT = re.compile(r"([0-9a-f]{2})-([0-9a-f]{32})-([0-9a-f]{16})-[0-9a-f]{2}")
_VERSION_00_LENGTH = 55
_VERSION_00 = "00"
# W3C Trace Context reserves version ff as invalid.
_INVALID_VERSION = "ff"
_FIELD_SEPARATOR = "-"
_TRACE_ID_BYTES = 16
_HEALTH_ROUTES = "/health/"
# RFC 9110's methods and PATCH. Any other is the client's own text, so it is logged the way
# OpenTelemetry's semantic conventions write an unknown method.
_KNOWN_METHODS = frozenset(
    {"CONNECT", "DELETE", "GET", "HEAD", "OPTIONS", "PATCH", "POST", "PUT", "TRACE"}
)
_OTHER_METHOD = "_OTHER"
_SERVER_ERROR = 500

_log = structlog.stdlib.get_logger(__name__)


def parse_trace_id(header_values: Sequence[str]) -> str | None:
    """Returns the trace-id of a valid ``traceparent``, as the core's ``Traceparent`` reads it.

    Valid means exactly one header value, lower-case hex, a version other than ``ff``, exactly 55
    characters for version 00, and for a later version at least 55, read in version 00's layout,
    with a ``-`` after its flags when longer; and neither the trace-id nor the parent-id all zeros.

    Args:
        header_values: every value the request sent for the header, possibly none.

    Returns:
        The 32-digit trace-id, or ``None`` when the header is missing or invalid.
    """
    if len(header_values) != 1:
        return None
    value = header_values[0]
    if len(value) < _VERSION_00_LENGTH or not _fits_its_version(value):
        return None
    fields = _VERSION_00_LAYOUT.fullmatch(value[:_VERSION_00_LENGTH])
    if fields is None or fields.group(1) == _INVALID_VERSION:
        return None
    trace_id, parent_id = fields.group(2), fields.group(3)
    if _is_all_zeros(trace_id) or _is_all_zeros(parent_id):
        return None
    return trace_id


def generate_trace_id() -> str:
    """Returns a new random trace-id: 32 lower-case hex digits, not all zeros, which W3C forbids."""
    while _is_all_zeros(trace_id := secrets.token_hex(_TRACE_ID_BYTES)):
        pass
    return trace_id


class TraceMiddleware:
    """Binds each HTTP request's trace ID to every line it logs, and logs the request when done.

    The ID is bound when a request starts and is not unbound when it ends. uvicorn logs a request
    that crashed after the app has returned, in the request's own task, and that line must keep the
    ID. uvicorn runs each request in a task of its own, but the task copies the context the
    protocol's callback ran in, which can still hold an earlier request's values
    (https://github.com/python/cpython/issues/140947), so binding starts by clearing what was there.
    A line uvicorn's protocol writes between two requests may still carry the previous request's
    ID: a mis-correlation, which holds no data.
    """

    def __init__(self, app: ASGIApp) -> None:
        """Wraps the application.

        Args:
            app: the ASGI application that answers the requests.
        """
        self._app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        """Answers one ASGI call, binding and logging only an HTTP request."""
        if scope["type"] != "http":
            await self._app(scope, receive, send)
            return
        values = [
            value.decode("latin-1") for name, value in scope["headers"] if name == _TRACEPARENT
        ]
        bind_trace_id(parse_trace_id(values) or generate_trace_id())
        started = perf_counter_ns()
        status: int | None = None

        async def send_noting_status(message: Message) -> None:
            nonlocal status
            if message["type"] == "http.response.start":
                status = message["status"]
            await send(message)

        try:
            await self._app(scope, receive, send_noting_status)
        finally:
            # An app that raised before answering is answered 500 by Starlette's outermost handler.
            _log_handled_request(scope, status or _SERVER_ERROR, started)


def _log_handled_request(scope: Scope, status: int, started: int) -> None:
    fields: dict[str, object] = {
        "http.request.method": method
        if (method := scope["method"]) in _KNOWN_METHODS
        else _OTHER_METHOD,
        "http.response.status_code": status,
        "event.duration": perf_counter_ns() - started,
    }
    # The matched route's template, never the path: a client chose that text.
    template = getattr(scope.get("route"), "path", None)
    if isinstance(template, str):
        fields["http.route"] = template
    # A health probe arrives every few seconds, so its line would fill an INFO log.
    level = (
        logging.DEBUG
        if isinstance(template, str) and template.startswith(_HEALTH_ROUTES)
        else logging.INFO
    )
    _log.log(level, "Request handled", **fields)


def _fits_its_version(value: str) -> bool:
    if value.startswith(_VERSION_00):
        return len(value) == _VERSION_00_LENGTH
    return len(value) == _VERSION_00_LENGTH or value[_VERSION_00_LENGTH] == _FIELD_SEPARATOR


def _is_all_zeros(digits: str) -> bool:
    return digits.strip("0") == ""
