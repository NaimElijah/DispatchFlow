"""A request's log lines carry its trace ID, and the line reporting it holds no body or raw path.

The ID comes from one valid `traceparent` header; otherwise the service makes a new one.
"""

import logging
import re

import pytest
import structlog
from fastapi import FastAPI
from fastapi.testclient import TestClient
from pydantic import BaseModel

from dispatchflow_optimizer.adapters.inbound.http import trace
from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from tests.adapters.inbound.http.lines import parse_json_lines, parse_request_lines
from tests.adapters.inbound.http.uvicorn_call import CRASH_MESSAGE, call_as_uvicorn

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
PARENT_ID = "00f067aa0ba902b7"
VALID = f"00-{TRACE_ID}-{PARENT_ID}-01"
HIGHER_VERSION = f"01-{TRACE_ID}-{PARENT_ID}-01"
UNMATCHED = "/v1/unknown"
TRACE_ID_SHAPE = re.compile(r"[0-9a-f]{32}")
PHONE = "0501234567"
LOGGER = "dispatchflow_optimizer.tests"


class Customer(BaseModel):
    name: str
    phone: str


def _is_valid_trace_id(trace_id: str) -> bool:
    return TRACE_ID_SHAPE.fullmatch(trace_id) is not None and trace_id != "0" * 32


def test_given_a_traceparent_when_a_request_is_logged_then_its_line_is_json_carrying_the_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get(UNMATCHED, headers={"traceparent": VALID})

    out = capsys.readouterr().out
    (line,) = parse_request_lines(out)
    assert line["traceId"] == TRACE_ID
    assert line["http"] == {"request": {"method": "GET"}, "response": {"status_code": 404}}
    assert line["event"]["duration"] >= 0
    assert line["log"]["level"] == "INFO"
    assert "testclient" not in out


def test_given_a_measured_request_when_it_is_logged_then_its_duration_is_exact_in_nanoseconds(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(trace, "perf_counter_ns", iter([1_000, 1_250_000]).__next__)

    TestClient(create_app()).get(UNMATCHED)

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert line["event"]["duration"] == 1_249_000


@pytest.mark.parametrize("header", [f"{HIGHER_VERSION}-what-comes-next", HIGHER_VERSION])
def test_given_a_later_versions_traceparent_when_a_request_is_logged_then_its_trace_id_is_kept(
    capsys: pytest.CaptureFixture[str], header: str
) -> None:
    TestClient(create_app()).get(UNMATCHED, headers={"traceparent": header})

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert line["traceId"] == TRACE_ID


def test_given_no_traceparent_when_a_request_is_logged_then_its_line_carries_a_fresh_valid_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get(UNMATCHED)

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert _is_valid_trace_id(line["traceId"])


@pytest.mark.parametrize(
    "headers",
    [
        pytest.param([("traceparent", VALID.upper())], id="upper case"),
        pytest.param([("traceparent", f"ff-{TRACE_ID}-{PARENT_ID}-01")], id="version ff"),
        pytest.param(
            [("traceparent", f"{HIGHER_VERSION}x")], id="later version running past its flags"
        ),
        pytest.param([("traceparent", f"{VALID}-extra")], id="version 00 longer than its layout"),
        pytest.param([("traceparent", f"00-{TRACE_ID}-{'0' * 16}-01")], id="all-zero parent-id"),
        pytest.param([("traceparent", f"00-{'0' * 32}-{PARENT_ID}-01")], id="all-zero trace-id"),
        pytest.param([("traceparent", VALID), ("traceparent", VALID)], id="two headers"),
        pytest.param([("traceparent", VALID[:-1])], id="version 00 shorter than its layout"),
        pytest.param(
            [("traceparent", HIGHER_VERSION[:-1])], id="later version shorter than version 00"
        ),
        pytest.param([("traceparent", f"01-{TRACE_ID}")], id="later version with a trace-id alone"),
    ],
)
def test_given_an_invalid_traceparent_when_logged_then_a_fresh_id_is_used_and_header_not_logged(
    capsys: pytest.CaptureFixture[str], headers: list[tuple[str, str]]
) -> None:
    TestClient(create_app()).get(UNMATCHED, headers=headers)

    out = capsys.readouterr().out
    (line,) = parse_request_lines(out)
    assert line["traceId"] != TRACE_ID
    assert _is_valid_trace_id(line["traceId"])
    for _, value in headers:
        assert value not in out


@pytest.mark.parametrize(
    ("body", "status"),
    [
        pytest.param(f'{{"name": "Dana Cohen", "phone": "{PHONE}"}}', 200, id="valid"),
        pytest.param(f'{{"name": "Dana Cohen", "phone": ["{PHONE}"]}}', 400, id="invalid"),
    ],
)
def test_given_a_request_body_when_the_request_is_handled_then_no_line_holds_it(
    capsys: pytest.CaptureFixture[str], body: str, status: int
) -> None:
    app = create_app()

    def register(customer: Customer) -> None:
        return None

    app.add_api_route("/v1/customers", register, methods=["POST"])

    response = TestClient(app).post(
        "/v1/customers", content=body, headers={"content-type": "application/json"}
    )

    assert response.status_code == status
    captured = capsys.readouterr()
    (line,) = parse_request_lines(captured.out)
    assert line["http"]["response"]["status_code"] == status
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_two_requests_when_the_second_has_no_traceparent_then_it_gets_a_new_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    client = TestClient(create_app())

    client.get(UNMATCHED, headers={"traceparent": VALID})
    client.get(UNMATCHED)

    first, second = parse_request_lines(capsys.readouterr().out)
    assert first["traceId"] == TRACE_ID
    assert second["traceId"] != TRACE_ID
    assert _is_valid_trace_id(second["traceId"])


def test_given_a_matched_route_when_a_request_is_logged_then_its_template_is_logged_not_its_path(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app: FastAPI = create_app()
    app.add_api_route("/v1/things/{thing_id}", lambda thing_id: {})

    TestClient(app).get(f"/v1/things/{PHONE}?phone={PHONE}")

    out = capsys.readouterr().out
    (line,) = parse_request_lines(out)
    assert line["http"]["route"] == "/v1/things/{thing_id}"
    assert line["http"]["response"]["status_code"] == 200
    assert PHONE not in out


def test_given_a_health_probe_when_it_is_answered_then_no_line_is_written_at_info(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get("/health/liveness")

    assert parse_json_lines(capsys.readouterr().out) == []


def test_given_an_endpoint_that_raises_when_it_is_called_then_its_line_carries_500_and_the_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app = create_app()

    def fails() -> None:
        raise RuntimeError("solver crashed")

    app.add_api_route("/v1/fails", fails)

    response = TestClient(app, raise_server_exceptions=False).get(
        "/v1/fails", headers={"traceparent": VALID}
    )

    assert response.status_code == 500
    (line,) = parse_request_lines(capsys.readouterr().out)
    assert line["traceId"] == TRACE_ID
    assert line["http"]["response"]["status_code"] == 500


def test_given_a_thread_pool_endpoint_when_it_logs_then_its_line_carries_the_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app = create_app()

    def solve() -> None:
        logging.getLogger(LOGGER).info("Solving")

    app.add_api_route("/v1/solve", solve)

    TestClient(app).get("/v1/solve", headers={"traceparent": VALID})

    (line,) = [
        line for line in parse_json_lines(capsys.readouterr().out) if line["message"] == "Solving"
    ]
    assert line["traceId"] == TRACE_ID


def test_given_an_endpoint_that_raises_when_uvicorn_logs_the_crash_then_its_line_keeps_the_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app = create_app()

    def fails() -> None:
        raise RuntimeError("solver crashed")

    app.add_api_route("/v1/fails", fails)

    call_as_uvicorn(app, "/v1/fails", [(b"traceparent", VALID.encode("ascii"))])

    (line,) = [
        line
        for line in parse_json_lines(capsys.readouterr().out)
        if line["message"] == CRASH_MESSAGE
    ]
    assert line["traceId"] == TRACE_ID
    assert line["log"] == {"level": "ERROR", "logger": "uvicorn.error"}
    assert line["error"]["type"] == "RuntimeError"


def test_given_a_value_an_earlier_request_left_when_a_request_starts_then_its_line_drops_it(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app = create_app()
    # uvicorn's task copies the context its protocol's callback ran in, which can still hold what
    # an earlier request bound.
    structlog.contextvars.bind_contextvars(solveId="earlier")

    call_as_uvicorn(app, UNMATCHED, [])

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert "solveId" not in line
    assert _is_valid_trace_id(line["traceId"])


def test_given_a_method_http_doesnt_define_when_logged_then_it_is_written_as_other(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).request("DANACOHEN", UNMATCHED)

    out = capsys.readouterr().out
    (line,) = parse_request_lines(out)
    assert line["http"]["request"]["method"] == "_OTHER"
    assert "DANACOHEN" not in out
