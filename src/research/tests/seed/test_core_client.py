"""The seed's client: the request it sends, the answer it returns and the errors it raises.

A canned `urllib` handler stands in for the network.
"""

import json
from collections.abc import Callable
from email.message import Message
from http.client import BadStatusLine
from io import BytesIO
from typing import Any
from urllib.request import HTTPHandler, Request
from urllib.response import addinfourl

import pytest

from dispatchflow_research.seed.core_client import (
    DEFAULT_CORE_URL,
    TIMEOUT_SECONDS,
    Answer,
    Call,
    CoreCallError,
    JsonObject,
    Send,
    core_url_from,
    http_sender,
    require_accepted,
)

CALL = Call("placeOrder", "POST", "/orders", {"date": "2026-12-30"}, {"If-Match": '"3"'})
CORE = "http://127.0.0.1:8080"


class CannedHttp(HTTPHandler):
    """Stands in for the network under urllib: it keeps each request and gives one answer."""

    def __init__(self, answer: Callable[[Request], addinfourl]) -> None:
        super().__init__()
        self.requests: list[Request] = []
        self._answer = answer

    def http_open(self, req: Request) -> Any:
        self.requests.append(req)
        return self._answer(req)


def network_answering(status: int, body: str, **headers: str) -> CannedHttp:
    def answer(request: Request) -> addinfourl:
        message = Message()
        for name, value in headers.items():
            message[name] = value
        response = addinfourl(BytesIO(body.encode()), message, request.full_url, status)
        response.msg = "reason"  # type: ignore[attr-defined]  # urllib reads it off http.client's answer
        return response

    return CannedHttp(answer)


def network_failing_with(error: Exception) -> CannedHttp:
    def answer(_request: Request) -> addinfourl:
        raise error

    return CannedHttp(answer)


def sender(network: CannedHttp) -> Send:
    return http_sender(CORE, network)


def test_given_a_call_when_sent_then_its_method_path_body_and_headers_go_out() -> None:
    network = network_answering(201, '{"orderId": "order-1"}', ETag='"0"')

    answer = sender(network)(CALL)

    [request] = network.requests
    assert request.full_url == "http://127.0.0.1:8080/api/v1/orders"
    assert request.get_method() == "POST"
    assert isinstance(request.data, bytes)
    assert json.loads(request.data) == {"date": "2026-12-30"}
    assert request.get_header("Content-type") == "application/json"
    assert request.get_header("If-match") == '"3"'
    assert request.timeout == TIMEOUT_SECONDS
    assert answer == Answer(201, '"0"', {"orderId": "order-1"})


def test_given_a_proxy_on_the_laptop_when_sent_then_the_call_goes_straight_to_the_core(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("HTTP_PROXY", "http://proxy.test:3128")
    monkeypatch.delenv("NO_PROXY", raising=False)
    network = network_answering(200, "{}")

    sender(network)(CALL)

    [request] = network.requests
    assert request.host == "127.0.0.1:8080"
    assert not request.has_proxy()


def test_given_a_call_with_no_body_when_sent_then_none_goes_out() -> None:
    network = network_answering(200, '{"drivers": []}')

    answer = sender(network)(Call("listDrivers", "GET", "/fleet/drivers"))

    [request] = network.requests
    assert request.get_method() == "GET"
    assert request.data is None
    assert answer.etag is None


def test_given_a_204_when_sent_then_its_body_reads_as_empty() -> None:
    assert sender(network_answering(204, "", ETag='"1"'))(CALL) == Answer(204, '"1"', {})


def test_given_a_problem_when_sent_then_it_is_answered_not_raised() -> None:
    answer = sender(network_answering(422, '{"code": "DATE_IN_PAST"}'))(CALL)

    assert answer == Answer(422, None, {"code": "DATE_IN_PAST"})


@pytest.mark.parametrize("body", ["<html>nginx</html>", "[]", ""])
@pytest.mark.parametrize("status", [200, 502])
def test_given_an_answer_that_is_no_json_object_when_sent_then_it_asks_whether_that_is_the_core(
    status: int, body: str
) -> None:
    with pytest.raises(
        CoreCallError, match=f"placeOrder: .*answered {status}.*other than the core"
    ):
        sender(network_answering(status, body))(CALL)


@pytest.mark.parametrize(
    "error", [ConnectionRefusedError("refused"), TimeoutError("slow"), BadStatusLine("SSH-2.0")]
)
def test_given_no_core_when_sent_then_it_names_the_operation_the_address_and_the_commands(
    error: Exception,
) -> None:
    with pytest.raises(CoreCallError, match=f"placeOrder: no core answers at {CORE}.*just dev"):
        sender(network_failing_with(error))(CALL)


def test_given_an_accepted_answer_when_checked_then_it_comes_back() -> None:
    answer = Answer(201, None, {})

    assert require_accepted(CALL, answer) is answer


def test_given_a_400_when_checked_then_each_failing_field_and_parameter_is_named() -> None:
    body = {
        "title": "Bad Request",
        "code": "INVALID_REQUEST",
        "params": {},
        "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
        "errors": [
            {"code": "REQUIRED", "pointer": "/weight"},
            {"code": "TOO_LARGE", "pointer": "/serviceTimeMinutes", "params": {"max": 1440}},
            {"code": "WRONG_FORMAT", "parameter": {"name": "If-Match", "in": "header"}},
            {"code": "UNREADABLE_BODY"},
        ],
    }

    with pytest.raises(CoreCallError) as refused:
        require_accepted(CALL, Answer(400, None, body))

    assert str(refused.value) == (
        "placeOrder was refused: 400 Bad Request, INVALID_REQUEST "
        "(trace 4bf92f3577b34da6a3ce929d0e0e4736)\n"
        "  REQUIRED at /weight\n"
        '  TOO_LARGE at /serviceTimeMinutes {"max": 1440}\n'
        "  WRONG_FORMAT at If-Match\n"
        "  UNREADABLE_BODY"
    )


@pytest.mark.parametrize(
    "body",
    [
        {"detail": "Not Found"},
        {"timestamp": "2026-12-24", "status": 404, "error": "Not Found", "path": "/api/v1/orders"},
    ],
)
def test_given_a_refusal_that_is_no_problem_when_checked_then_it_asks_whether_that_is_the_core(
    body: JsonObject,
) -> None:
    with pytest.raises(CoreCallError, match="placeOrder: .*answered 404.*other than the core"):
        require_accepted(CALL, Answer(404, None, body))


@pytest.mark.parametrize("environment", [{}, {"DISPATCHFLOW_CORE_URL": ""}])
def test_given_no_address_when_read_then_it_is_the_dev_core_by_its_ipv4_address(
    environment: dict[str, str],
) -> None:
    assert core_url_from(environment) == DEFAULT_CORE_URL == "http://127.0.0.1:8080"


@pytest.mark.parametrize("address", ["http://127.0.0.1:9000", "https://localhost:8443"])
def test_given_an_address_when_read_then_it_is_used_without_its_last_slash(address: str) -> None:
    assert core_url_from({"DISPATCHFLOW_CORE_URL": f"{address}/"}) == address
