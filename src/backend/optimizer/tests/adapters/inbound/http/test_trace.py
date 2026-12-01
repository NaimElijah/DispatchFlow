import re

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from tests.adapters.inbound.http.lines import json_lines, request_lines

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
PARENT_ID = "00f067aa0ba902b7"
VALID = f"00-{TRACE_ID}-{PARENT_ID}-01"
HIGHER_VERSION = f"01-{TRACE_ID}-{PARENT_ID}-01"
UNMATCHED = "/v1/unknown"
TRACE_ID_SHAPE = re.compile(r"[0-9a-f]{32}")


def _fresh(trace_id: str) -> bool:
    return TRACE_ID_SHAPE.fullmatch(trace_id) is not None and trace_id != "0" * 32


def test_given_a_traceparent_when_a_request_is_logged_then_its_line_is_json_carrying_the_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get(UNMATCHED, headers={"traceparent": VALID})

    (line,) = request_lines(capsys.readouterr().out)
    assert line["traceId"] == TRACE_ID
    assert line["http"] == {"request": {"method": "GET"}, "response": {"status_code": 404}}
    assert line["event"]["duration"] >= 0
    assert line["log"]["level"] == "INFO"


@pytest.mark.parametrize("header", [f"{HIGHER_VERSION}-what-comes-next", HIGHER_VERSION])
def test_given_a_later_versions_traceparent_when_a_request_is_logged_then_its_trace_id_is_kept(
    capsys: pytest.CaptureFixture[str], header: str
) -> None:
    TestClient(create_app()).get(UNMATCHED, headers={"traceparent": header})

    (line,) = request_lines(capsys.readouterr().out)
    assert line["traceId"] == TRACE_ID


def test_given_no_traceparent_when_a_request_is_logged_then_its_line_carries_a_fresh_valid_trace_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get(UNMATCHED)

    (line,) = request_lines(capsys.readouterr().out)
    assert _fresh(line["traceId"])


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
    (line,) = request_lines(out)
    assert line["traceId"] != TRACE_ID
    assert _fresh(line["traceId"])
    for _, value in headers:
        assert value not in out


def test_given_a_request_body_when_the_request_is_handled_then_no_line_holds_it(
    capsys: pytest.CaptureFixture[str],
) -> None:
    body = b'{"name": "Dana Cohen", "phone": "0501234567", "location": [31.2518, 34.7913]}'

    TestClient(create_app()).post(UNMATCHED, content=body)

    out = capsys.readouterr().out
    assert request_lines(out)
    for value in ("Dana Cohen", "0501234567", "31.2518"):
        assert value not in out


def test_given_two_requests_when_the_second_has_no_traceparent_then_it_gets_a_new_id(
    capsys: pytest.CaptureFixture[str],
) -> None:
    client = TestClient(create_app())

    client.get(UNMATCHED, headers={"traceparent": VALID})
    client.get(UNMATCHED)

    first, second = request_lines(capsys.readouterr().out)
    assert first["traceId"] == TRACE_ID
    assert second["traceId"] != TRACE_ID
    assert _fresh(second["traceId"])


def test_given_a_matched_route_when_a_request_is_logged_then_its_template_is_logged_not_its_path(
    capsys: pytest.CaptureFixture[str],
) -> None:
    app: FastAPI = create_app()
    app.add_api_route("/v1/things/{thing_id}", lambda thing_id: {})

    TestClient(app).get("/v1/things/0501234567")

    out = capsys.readouterr().out
    (line,) = request_lines(out)
    assert line["http"]["route"] == "/v1/things/{thing_id}"
    assert line["http"]["response"]["status_code"] == 200
    assert "0501234567" not in out


def test_given_a_health_probe_when_it_is_answered_then_no_line_is_written_at_info(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).get("/health/liveness")

    assert json_lines(capsys.readouterr().out) == []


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
    (line,) = request_lines(capsys.readouterr().out)
    assert line["traceId"] == TRACE_ID
    assert line["http"]["response"]["status_code"] == 500


def test_given_a_method_http_doesnt_define_when_logged_then_it_is_written_as_other(
    capsys: pytest.CaptureFixture[str],
) -> None:
    TestClient(create_app()).request("DANACOHEN", UNMATCHED)

    out = capsys.readouterr().out
    (line,) = request_lines(out)
    assert line["http"]["request"]["method"] == "_OTHER"
    assert "DANACOHEN" not in out
