"""Sends one call of the core's client API over HTTP, with Python's standard library alone.

`Send` is the one function every call goes through, so a test puts a fake in its place and touches
no network. The calls carry no credential: a development core signs in the laptop's own calls as the
seeded Dispatcher (ADR-140 decision 4), so a deployed core answers every one of them 401.
"""

import json
from collections.abc import Callable, Mapping
from dataclasses import dataclass, field
from http import HTTPStatus
from http.client import HTTPException
from typing import Any, Final
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import OpenerDirector, Request, build_opener

CORE_URL_VARIABLE: Final = "DISPATCHFLOW_CORE_URL"
"""The variable that moves the core's address, which the web app's dev server reads too."""
DEFAULT_CORE_URL: Final = "http://127.0.0.1:8080"
"""Where `just dev` and `just core-run` serve the core.

It is never `localhost`: Windows tries that name's IPv6 address first, where the stack publishes
nothing, and waits two seconds before each call falls back to IPv4.
"""
API_ROOT: Final = "/api/v1"
TIMEOUT_SECONDS: Final = 30
"""Longer than the core waits for a lock before it answers 503, so its answer always arrives."""

type JsonObject = dict[str, Any]


@dataclass(frozen=True)
class Call:
    """One call: its `operationId`, method and path under the API's root, body and headers."""

    operation: str
    method: str
    path: str
    body: JsonObject | None = None
    headers: Mapping[str, str] = field(default_factory=dict)


@dataclass(frozen=True)
class Answer:
    """The core's answer, a refusal included: its status, its `ETag` and its body, `{}` for none."""

    status: int
    etag: str | None
    body: JsonObject


type Send = Callable[[Call], Answer]
"""Sends a call and gives its answer, whatever its status.

It raises `CoreCallError` when no answer of the core's arrives.
"""


class CoreCallError(Exception):
    """Raised when a call got no answer, or a refusal; its message names the operation."""


def core_url_from(environment: Mapping[str, str]) -> str:
    """The core's address from `DISPATCHFLOW_CORE_URL`, or the default when it is unset or empty.

    Raises:
        ValueError: When the variable holds anything but an http or https URL with a host.
    """
    url = environment.get(CORE_URL_VARIABLE) or DEFAULT_CORE_URL
    refusal = f"{CORE_URL_VARIABLE} must be an http or https URL with a host"
    try:
        parts = urlsplit(url)
    except ValueError as malformed:
        raise ValueError(refusal) from malformed
    if parts.scheme not in {"http", "https"} or not parts.hostname:
        raise ValueError(refusal)
    return url.rstrip("/")


def http_sender(core_url: str, opener: OpenerDirector | None = None) -> Send:
    """The function that sends each call to the core at the address.

    Args:
        core_url: The core's address, as `core_url_from` gives it.
        opener: What opens the requests; urllib's own when None.

    Returns:
        A `Send`, which raises `CoreCallError` when nothing answers at the address within
        `TIMEOUT_SECONDS`, or what answers isn't JSON.
    """
    network = opener or build_opener()

    def send(call: Call) -> Answer:
        request = Request(
            f"{core_url}{API_ROOT}{call.path}",
            data=None if call.body is None else json.dumps(call.body).encode(),
            headers={"Content-Type": "application/json", **call.headers},
            method=call.method,
        )
        try:
            try:
                response = network.open(request, timeout=TIMEOUT_SECONDS)
            except HTTPError as refused:
                # A refusal is an answer like any other: the caller decides what it means.
                response = refused
            with response:
                status, etag, text = response.status, response.headers["ETag"], response.read()
        except (OSError, HTTPException) as unreachable:
            # urllib wraps a refused connection in a URLError, whose reason is the plain error.
            reason = getattr(unreachable, "reason", unreachable)
            raise CoreCallError(
                f"{call.operation}: no core answers at {core_url} ({reason}). "
                "Start it with just dev or just core-run."
            ) from unreachable
        return Answer(status, etag, _json_object(call, core_url, status, text))

    return send


def accepted(call: Call, answer: Answer) -> Answer:
    """The answer, once it is known not to be a refusal.

    Raises:
        CoreCallError: When the core refused the call, with the problem's title, code, `params` and
            failing fields, and its trace ID to find it in the core's log by. The contract keeps
            personal data out of all of them.
    """
    if answer.status < HTTPStatus.BAD_REQUEST:
        return answer
    problem = answer.body
    params = f" {json.dumps(problem['params'], ensure_ascii=False)}" if problem["params"] else ""
    failing = "".join(f"\n  {_failing_item(item)}" for item in problem.get("errors", []))
    raise CoreCallError(
        f"{call.operation} was refused: {answer.status} {problem['title']}, {problem['code']}"
        f"{params} (trace {problem['traceId']}){failing}"
    )


def _failing_item(item: JsonObject) -> str:
    """One entry of a problem's `errors`: its code and where it failed, when it says where."""
    place = item.get("pointer") or item.get("parameter", {}).get("name")
    return f"{item['code']} at {place}" if place else str(item["code"])


def _json_object(call: Call, core_url: str, status: int, text: bytes) -> JsonObject:
    if status == HTTPStatus.NO_CONTENT:
        return {}
    try:
        body = json.loads(text)
    except ValueError:
        body = None
    if not isinstance(body, dict):
        raise CoreCallError(
            f"{call.operation}: {core_url} answered {status} with no JSON object. "
            "Is something other than the core listening there?"
        )
    return body
