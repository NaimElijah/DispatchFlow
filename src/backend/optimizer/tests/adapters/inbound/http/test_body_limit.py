"""The 2 MiB cap on a request's body: a route that reads past it answers a 413 Problem (ADR-199)."""

import asyncio
import json
from collections.abc import AsyncIterator, Iterator
from typing import Any

import pytest
from fastapi.testclient import TestClient
from httpx2 import ASGITransport, AsyncClient, Response

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from tests.adapters.inbound.http.clients import loaded_client
from tests.adapters.inbound.http.lines import parse_request_lines
from tests.adapters.inbound.http.solve_bodies import daily_body, order, vehicle
from tests.application.fakes import FAKE

CAP = 2 * 1024 * 1024
CHUNK = 64 * 1024
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
HEADERS = {
    "content-type": "application/json",
    "traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01",
}


def body_padded_to(length: int) -> bytes:
    """A valid day's body, filled to `length` bytes with the spaces JSON allows after it."""
    return json.dumps(daily_body(solver=FAKE)).encode().ljust(length)


@pytest.fixture(scope="module")
def client() -> Iterator[TestClient]:
    with loaded_client() as loaded:
        yield loaded


def post(client: TestClient, content: bytes, path: str = "/v1/solve") -> Response:
    return client.post(path, content=content, headers=HEADERS)


def assert_too_large(response: Response) -> None:
    assert response.status_code == 413, response.text
    assert response.headers["content-type"] == "application/problem+json"
    assert response.json() == {
        "type": "about:blank",
        "title": "Content Too Large",
        "status": 413,
        "code": "BODY_TOO_LARGE",
        "params": {},
        "traceId": TRACE_ID,
    }


def test_given_a_body_at_the_cap_when_posted_then_it_is_solved(client: TestClient) -> None:
    assert post(client, body_padded_to(CAP)).status_code == 200


def test_given_a_body_past_the_cap_that_declares_its_length_when_posted_then_413_as_a_problem(
    capsys: pytest.CaptureFixture[str],
) -> None:
    with loaded_client() as client:
        assert_too_large(post(client, body_padded_to(CAP + 1)))

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert line["http"]["response"]["status_code"] == 413


def test_given_a_chunked_body_past_the_cap_when_posted_then_413_and_the_rest_is_not_read() -> None:
    # A chunked body declares no length, so only counting it can stop it. The test client would hand
    # the app the whole body at once; this transport hands it over a chunk at a time.
    sent = 0

    async def body_chunks() -> AsyncIterator[bytes]:
        nonlocal sent
        for start in range(0, 2 * CAP, CHUNK):
            sent += CHUNK
            yield body[start : start + CHUNK]

    async def post_chunked_body() -> Response:
        # Refused while the body is read, so no worker is needed, and none is started.
        transport = ASGITransport(app=create_app())
        async with AsyncClient(transport=transport, base_url="http://test") as client:
            return await client.post("/v1/solve", content=body_chunks(), headers=HEADERS)

    body = body_padded_to(2 * CAP)

    assert_too_large(asyncio.run(post_chunked_body()))
    assert sent == CAP + CHUNK


def test_given_a_body_past_the_cap_on_a_path_no_route_serves_when_posted_then_404(
    client: TestClient,
) -> None:
    response = post(client, body_padded_to(CAP + 1), "/v1/nowhere")

    assert (response.status_code, response.json()["code"]) == (404, "NOT_FOUND")


def test_given_the_largest_day_the_system_allows_when_posted_then_it_is_solved(
    client: TestClient,
) -> None:
    # The contract's 200 orders and 15 vehicles, over OSRM's table limit of 256 locations
    # (compose.dev.yaml), with every order's optional pin.
    side = 256
    table = [[0 if row == column else 600 for column in range(side)] for row in range(side)]
    body: dict[str, Any] = daily_body(
        solver=FAKE,
        orders=[order(pin={"kind": "TO_VEHICLE", "vehicleIndex": 0}) for _ in range(200)],
        vehicles=[vehicle(driverIndex=index) for index in range(15)],
        drivers=15,
        durations=table,
        distances=table,
    )

    content = json.dumps(body).encode()

    assert len(content) * 2 < CAP
    assert post(client, content).status_code == 200
