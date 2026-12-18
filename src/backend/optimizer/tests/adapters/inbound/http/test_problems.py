"""Every error `POST /v1/solve` answers, as the contract's `Problem` (#156's review, 16 and 19)."""

import json
from collections.abc import Sequence
from typing import Any

import pytest
from fastapi.testclient import TestClient
from httpx2 import Response

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.application.ports import Solver
from tests.adapters.inbound.http.lines import json_lines
from tests.adapters.inbound.http.solve_bodies import DURATIONS, daily_body, order
from tests.adapters.inbound.http.uvicorn_call import call_as_uvicorn
from tests.application.fakes import FAKE, FakeSolver, raising, serving

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
TRACEPARENT = {"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"}
TRACEPARENT_VALUE = TRACEPARENT["traceparent"].encode("ascii")
PROBLEM_JSON = "application/problem+json"
UNEXPECTED_LINE = "Request failed unexpectedly"


def send(
    method: str,
    path: str,
    body: dict[str, Any] | None = None,
    solvers: Sequence[Solver] | None = None,
) -> Response:
    # The server's own error is answered, not raised into the test: the test reads the answer.
    with TestClient(create_app(solvers), raise_server_exceptions=False) as client:
        return client.request(method, path, json=body, headers=TRACEPARENT)


def problem(response: Response, status: int, title: str, code: str) -> dict[str, Any]:
    """Checks a Problem's fixed members and returns the body, so a test checks its params."""
    assert response.status_code == status, response.text
    assert response.headers["content-type"] == PROBLEM_JSON
    body: dict[str, Any] = response.json()
    assert {key: body[key] for key in ("type", "title", "status", "code", "traceId")} == {
        "type": "about:blank",
        "title": title,
        "status": status,
        "code": code,
        "traceId": TRACE_ID,
    }
    assert set(body) == {"type", "title", "status", "code", "params", "traceId"}
    return body


def test_given_an_unknown_solver_when_posted_then_422_with_its_code() -> None:
    response = send("POST", "/v1/solve", daily_body(solver="gurobi"))

    body = problem(response, 422, "Unprocessable Content", "UNKNOWN_SOLVER")
    assert body["params"] == {"solver": "gurobi"}


def test_given_an_iteration_budget_when_posted_then_422_with_its_code() -> None:
    # OR-Tools counts no iterations (ADR-184).
    budget = {"kind": "ITERATION_LIMIT", "iterations": 100}

    response = send("POST", "/v1/solve", daily_body(budget=budget))

    body = problem(response, 422, "Unprocessable Content", "UNSUPPORTED_BUDGET")
    assert body["params"] == {"solver": "ortools", "budget": "ITERATION_LIMIT"}


def test_given_a_matrix_of_the_wrong_length_when_posted_then_422_invalid_problem_naming_no_location() -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    body = daily_body()
    body["inputs"]["matrix"]["locationCount"] = 2

    response = send("POST", "/v1/solve", body)

    # NFR-19: the domain's message names sizes and values, so the answer carries none of it.
    assert problem(response, 422, "Unprocessable Content", "INVALID_PROBLEM")["params"] == {}


def test_given_a_location_past_the_matrix_when_posted_then_422_invalid_problem() -> None:
    response = send("POST", "/v1/solve", daily_body(orders=[order(locationIndex=len(DURATIONS))]))

    assert problem(response, 422, "Unprocessable Content", "INVALID_PROBLEM")["params"] == {}


def test_given_a_solver_returning_an_index_past_the_problem_when_posted_then_500_unexpected_error_naming_no_location(  # noqa: E501 -- the issue's Given/When/Then name
    capsys: pytest.CaptureFixture[str],
) -> None:
    response = send("POST", "/v1/solve", daily_body(solver=FAKE), [FakeSolver(serving(9))])

    assert problem(response, 500, "Internal Server Error", "UNEXPECTED_ERROR")["params"] == {}
    (failed,) = [
        line for line in json_lines(capsys.readouterr().out) if line["message"] == UNEXPECTED_LINE
    ]
    # The line names the error's type and never its message or stack trace, which quote the
    # solution's stop 9. The line's own `error` member is kept for exc_info, so the type sits
    # under labels (ADR-165).
    assert failed["labels"] == {"error": {"type": "InvalidSolutionError"}}
    assert failed["log"]["level"] == "ERROR"
    assert failed["traceId"] == TRACE_ID
    assert "error" not in failed


def test_given_a_solver_raising_an_error_nobody_expects_when_posted_then_500_logging_only_its_type(
    capsys: pytest.CaptureFixture[str],
) -> None:
    fake = FakeSolver(raising(RuntimeError("customer at 31.25, 34.79")))

    response = send("POST", "/v1/solve", daily_body(solver=FAKE), [fake])

    assert problem(response, 500, "Internal Server Error", "UNEXPECTED_ERROR")["params"] == {}
    captured = capsys.readouterr()
    (failed,) = [line for line in json_lines(captured.out) if line["message"] == UNEXPECTED_LINE]
    assert failed["labels"] == {"error": {"type": "RuntimeError"}}
    # Answered inside the app, so the server never logs the error again with its message.
    assert "31.25" not in captured.out + captured.err


def test_given_a_path_no_route_serves_when_requested_then_404_as_a_problem() -> None:
    response = send("GET", "/v1/nowhere")

    assert problem(response, 404, "Not Found", "NOT_FOUND")["params"] == {}


def test_given_a_get_on_the_solve_when_requested_then_405_naming_the_allowed_method() -> None:
    response = send("GET", "/v1/solve")

    assert problem(response, 405, "Method Not Allowed", "METHOD_NOT_ALLOWED")["params"] == {}
    assert response.headers["allow"] == "POST"


def test_given_an_error_nobody_expects_when_served_by_uvicorn_then_no_line_holds_its_message(
    capsys: pytest.CaptureFixture[str],
) -> None:
    # Starlette's outermost handler re-raises after answering, and uvicorn then logs the error with
    # its message; the test client hides that, so this calls the app as uvicorn does.
    fake = FakeSolver(raising(RuntimeError("customer at 31.25, 34.79")))
    body = json.dumps(daily_body(solver=FAKE)).encode()
    headers = [(b"content-type", b"application/json"), (b"traceparent", TRACEPARENT_VALUE)]

    call_as_uvicorn(create_app([fake]), "/v1/solve", headers, method="POST", body=body)

    captured = capsys.readouterr()
    assert "31.25" not in captured.out + captured.err
