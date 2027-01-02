"""The solve's lane as the core meets it (ADR-199).

Its 500, 503 and 504 answers, the two health probes and the solver's time settings.
`tests/adapters/inbound/worker/test_lanes.py` holds the lane's own cases.
"""

import time
from collections.abc import Iterator
from concurrent.futures import ThreadPoolExecutor

import pytest
from fastapi.testclient import TestClient
from httpx2 import Response
from pydantic import ValidationError

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget
from tests.adapters.inbound.http.clients import PATIENCE_SECONDS, loaded_client, wait_until_ready
from tests.adapters.inbound.http.lines import parse_json_lines
from tests.adapters.inbound.http.solve_bodies import daily_body
from tests.adapters.inbound.worker.targets import (
    CRASHING,
    HANGING,
    fake_solvers_worker,
    never_loaded_worker,
    unloadable_worker,
)
from tests.application.fakes import FAKE

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
SOON = "0.05"


def solve(client: TestClient, solver: str, budget: dict[str, object] | None = None) -> Response:
    return client.post(
        "/v1/solve",
        json=daily_body(solver=solver, budget=budget),
        headers={"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"},
    )


def assert_problem(response: Response, status: int, title: str, code: str) -> None:
    assert response.status_code == status, response.text
    assert response.headers["content-type"] == "application/problem+json"
    body = response.json()
    assert len(body.pop("traceId")) == len(TRACE_ID)
    assert body == {
        "type": "about:blank",
        "title": title,
        "status": status,
        "code": code,
        "params": {},
    }


def assert_not_ready(response: Response) -> None:
    assert_problem(response, 503, "Service Unavailable", "LANE_NOT_READY")


@pytest.fixture(scope="module")
def busy_client() -> Iterator[TestClient]:
    """A client whose lane is running a solve that never ends."""
    with ThreadPoolExecutor(1) as elsewhere, loaded_client(fake_solvers_worker) as client:
        hanging = elsewhere.submit(solve, client, HANGING)
        # A solve is taken until the hanging one is, and the lane refuses it from then on. One taken
        # first has the hanging one refused, so that is sent again.
        deadline = time.monotonic() + PATIENCE_SECONDS
        while (last := solve(client, FAKE)).status_code == 200:
            assert time.monotonic() < deadline, "the lane never took the hanging solve"
            if hanging.done():
                hanging = elsewhere.submit(solve, client, HANGING)
        # Any other answer would leave the tests probing a lane that runs nothing.
        assert_not_ready(last)
        yield client


def test_given_a_solve_in_progress_when_liveness_probed_then_answered_at_once(
    busy_client: TestClient,
) -> None:
    assert busy_client.get("/health/liveness").json() == {"status": "UP"}


def test_given_a_solve_in_progress_when_readiness_probed_then_200(busy_client: TestClient) -> None:
    response = busy_client.get("/health/readiness")

    assert (response.status_code, response.json()) == (200, {"status": "UP"})


def test_given_a_busy_lane_when_a_second_solve_is_posted_then_503_lane_not_ready(
    busy_client: TestClient,
) -> None:
    response = solve(busy_client, FAKE)

    assert_not_ready(response)
    assert response.json()["traceId"] == TRACE_ID


@pytest.mark.parametrize("target", [never_loaded_worker, unloadable_worker])
def test_given_a_worker_that_has_not_loaded_when_probed_or_posted_then_503_lane_not_ready(
    target: WorkerTarget,
) -> None:
    with TestClient(create_app(target)) as client:
        assert_not_ready(client.get("/health/readiness"))
        assert_not_ready(solve(client, FAKE))
        assert client.get("/health/liveness").status_code == 200


@pytest.mark.parametrize(
    "budget",
    [
        pytest.param({"kind": "TIME_LIMIT", "seconds": 1}, id="time limit"),
        pytest.param({"kind": "SOLUTION_LIMIT", "solutions": 1}, id="solution limit"),
    ],
)
def test_given_a_worker_that_never_answers_when_its_deadline_passes_then_504_and_it_is_replaced(
    budget: dict[str, object], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_SOLVER_GRACE_SECONDS", SOON)
    if budget["kind"] != "TIME_LIMIT":
        monkeypatch.setenv("DISPATCHFLOW_SOLVER_LONGEST_LIMIT_SECONDS", SOON)

    with loaded_client(fake_solvers_worker) as client:
        assert_problem(solve(client, HANGING, budget), 504, "Gateway Timeout", "SOLVE_TIMEOUT")

        assert_not_ready(solve(client, FAKE))
        assert_not_ready(client.get("/health/readiness"))
        wait_until_ready(client)


def test_given_a_worker_that_crashes_in_a_solve_when_posted_then_500_and_a_new_worker_answers(
    capsys: pytest.CaptureFixture[str],
) -> None:
    with loaded_client(fake_solvers_worker) as client:
        assert_problem(solve(client, CRASHING), 500, "Internal Server Error", "UNEXPECTED_ERROR")

        wait_until_ready(client)
        assert solve(client, FAKE).status_code == 200

    # The second worker's start came from the crashed solve, and is no part of that request.
    ready = [
        line
        for line in parse_json_lines(capsys.readouterr().out)
        if line["message"] == "Solver worker ready"
    ]
    assert len(ready) == 2
    assert TRACE_ID not in str(ready)


@pytest.mark.parametrize(
    "name",
    [
        "DISPATCHFLOW_SOLVER_GRACE_SECONDS",
        "DISPATCHFLOW_SOLVER_LONGEST_LIMIT_SECONDS",
        "DISPATCHFLOW_SOLVER_RESTART_PAUSE_SECONDS",
    ],
)
def test_given_a_limit_that_is_no_time_when_the_service_starts_then_it_fails(
    name: str, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv(name, "0")

    with pytest.raises(ValidationError):
        create_app(fake_solvers_worker)
