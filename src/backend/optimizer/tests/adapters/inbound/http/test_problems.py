"""The service's error answers 400, 404, 405, 422 and 500, each as the contract's `Problem`.

`test_body_limit.py` holds the 413's cases, and `test_lanes.py` the 503's and 504's.
"""

import json
import time
from collections.abc import Callable, Iterator, Sequence
from typing import Any

import pytest
from fastapi.testclient import TestClient
from httpx2 import Response

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from tests.adapters.inbound.http.clients import loaded_client
from tests.adapters.inbound.http.lines import parse_json_lines
from tests.adapters.inbound.http.solve_bodies import (
    DURATIONS,
    daily_body,
    order,
    vehicle,
    with_value_at,
)
from tests.adapters.inbound.http.uvicorn_call import CRASH_MESSAGE, call_as_uvicorn
from tests.adapters.inbound.worker.targets import BROKEN, PAST_THE_PROBLEM, wrong_outcome_worker
from tests.application.fakes import FAKE

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
TRACEPARENT = {"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"}
TRACEPARENT_VALUE = TRACEPARENT["traceparent"].encode("ascii")
PROBLEM_JSON = "application/problem+json"
UNEXPECTED_LINE = "Request failed unexpectedly"


@pytest.fixture(scope="module")
def client() -> Iterator[TestClient]:
    with loaded_client() as loaded:
        yield loaded


def send(
    client: TestClient, method: str, path: str, body: dict[str, Any] | None = None
) -> Response:
    return client.request(method, path, json=body, headers=TRACEPARENT)


def assert_problem(response: Response, status: int, title: str, code: str) -> dict[str, Any]:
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


def test_given_an_unknown_solver_when_posted_then_422_with_its_code(client: TestClient) -> None:
    response = send(client, "POST", "/v1/solve", daily_body(solver="gurobi"))

    body = assert_problem(response, 422, "Unprocessable Content", "UNKNOWN_SOLVER")
    assert body["params"] == {"solver": "gurobi"}


def test_given_a_solver_name_no_solver_could_have_when_posted_then_400_and_it_is_not_sent_back(
    client: TestClient,
) -> None:
    name = "a" * 10_000

    response = send(client, "POST", "/v1/solve", daily_body(solver=name))

    assert response.status_code == 400
    assert response.json()["errors"] == [{"code": "WRONG_FORMAT", "pointer": "/solver"}]


def test_given_an_unknown_key_in_capitals_when_posted_then_400_naming_it(
    client: TestClient,
) -> None:
    response = send(client, "POST", "/v1/solve", daily_body(orders=[order(ORDER_ID=1)]))

    assert response.json()["errors"] == [
        {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs/orders/0/ORDER_ID"}
    ]


@pytest.mark.parametrize(
    "content",
    [b"[" * 100_000, b'{"seed": ' + b"9" * 5_000 + b"}"],
    ids=["nested too deeply", "a number too long to read"],
)
def test_given_a_body_the_parser_gives_up_on_when_posted_then_400_unreadable_body(
    client: TestClient, content: bytes
) -> None:
    headers = TRACEPARENT | {"content-type": "application/json"}

    response = client.post("/v1/solve", content=content, headers=headers)

    body = response.json()
    assert (response.status_code, body["code"]) == (400, "INVALID_REQUEST")
    assert body["errors"] == [{"code": "UNREADABLE_BODY", "pointer": ""}]


def test_given_an_iteration_budget_when_posted_then_422_with_its_code(client: TestClient) -> None:
    # OR-Tools counts no iterations (ADR-184).
    budget = {"kind": "ITERATION_LIMIT", "iterations": 100}

    response = send(client, "POST", "/v1/solve", daily_body(budget=budget))

    body = assert_problem(response, 422, "Unprocessable Content", "UNSUPPORTED_BUDGET")
    assert body["params"] == {"solver": "ortools", "budget": "ITERATION_LIMIT"}


def test_given_a_matrix_of_the_wrong_length_when_posted_then_422_invalid_problem_naming_no_location(
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    body = daily_body()
    body["inputs"]["matrix"]["locationCount"] = 2

    response = send(client, "POST", "/v1/solve", body)

    # NFR-19: an error's message may quote the problem, so the answer carries none of it.
    assert assert_problem(response, 422, "Unprocessable Content", "INVALID_PROBLEM")["params"] == {}


def test_given_a_location_count_too_long_to_print_when_posted_then_422_invalid_problem(
    client: TestClient,
) -> None:
    # CPython prints no int of more than 4,300 digits, and the bytes this count calls for have
    # 4,401.
    count = 10**2_200
    body = with_value_at(daily_body(), ["inputs", "matrix", "locationCount"], count)

    response = send(client, "POST", "/v1/solve", body)

    assert assert_problem(response, 422, "Unprocessable Content", "INVALID_PROBLEM")["params"] == {}


def test_given_a_location_past_the_matrix_when_posted_then_422_invalid_problem(
    client: TestClient,
) -> None:
    response = send(
        client, "POST", "/v1/solve", daily_body(orders=[order(locationIndex=len(DURATIONS))])
    )

    assert assert_problem(response, 422, "Unprocessable Content", "INVALID_PROBLEM")["params"] == {}


def test_given_a_solver_returning_an_index_past_the_problem_when_posted_then_500_unexpected_error_naming_no_location(  # noqa: E501 -- the issue's Given/When/Then name
    capsys: pytest.CaptureFixture[str],
) -> None:
    with loaded_client() as client:
        response = send(client, "POST", "/v1/solve", daily_body(solver=PAST_THE_PROBLEM))

    assert (
        assert_problem(response, 500, "Internal Server Error", "UNEXPECTED_ERROR")["params"] == {}
    )
    (failed,) = [
        line
        for line in parse_json_lines(capsys.readouterr().out)
        if line["message"] == UNEXPECTED_LINE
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
    with loaded_client() as client:
        response = send(client, "POST", "/v1/solve", daily_body(solver=BROKEN))

    assert (
        assert_problem(response, 500, "Internal Server Error", "UNEXPECTED_ERROR")["params"] == {}
    )
    captured = capsys.readouterr()
    (failed,) = [
        line for line in parse_json_lines(captured.out) if line["message"] == UNEXPECTED_LINE
    ]
    assert failed["labels"] == {"error": {"type": "RuntimeError"}}
    # Answered inside the app, so the server never logs the error again with its message.
    assert "31.25" not in captured.out + captured.err


def test_given_a_path_no_route_serves_when_requested_then_404_as_a_problem(
    client: TestClient,
) -> None:
    response = send(client, "GET", "/v1/nowhere")

    assert assert_problem(response, 404, "Not Found", "NOT_FOUND")["params"] == {}


def test_given_a_get_on_the_solve_when_requested_then_405_naming_the_allowed_method(
    client: TestClient,
) -> None:
    response = send(client, "GET", "/v1/solve")

    assert assert_problem(response, 405, "Method Not Allowed", "METHOD_NOT_ALLOWED")["params"] == {}
    assert response.headers["allow"] == "POST"


def test_given_an_error_nobody_expects_when_served_by_uvicorn_then_it_logs_no_crash(
    capsys: pytest.CaptureFixture[str],
) -> None:
    # Starlette's outermost handler re-raises after answering, and uvicorn then logs the error with
    # its message; the test client hides that, so this calls the app as uvicorn does. The worker
    # answers with nonsense, so the error is raised in the HTTP process.
    body = json.dumps(daily_body(solver=FAKE)).encode()
    headers = [(b"content-type", b"application/json"), (b"traceparent", TRACEPARENT_VALUE)]

    call_as_uvicorn(
        create_app(wrong_outcome_worker),
        "/v1/solve",
        headers,
        method="POST",
        body=body,
        once_ready=True,
    )

    captured = capsys.readouterr()
    assert UNEXPECTED_LINE in [line["message"] for line in parse_json_lines(captured.out)]
    assert CRASH_MESSAGE.strip() not in captured.out + captured.err


def get_failing_items(response: Response) -> list[dict[str, Any]]:
    """Checks a 400's Problem and returns its failing items."""
    assert response.status_code == 400, response.text
    assert response.headers["content-type"] == PROBLEM_JSON
    body: dict[str, Any] = response.json()
    assert {key: body[key] for key in ("type", "title", "status", "code", "params", "traceId")} == {
        "type": "about:blank",
        "title": "Bad Request",
        "status": 400,
        "code": "INVALID_REQUEST",
        "params": {},
        "traceId": TRACE_ID,
    }
    found: list[dict[str, Any]] = body["errors"]
    return found


def test_given_a_request_missing_a_field_when_posted_then_400_invalid_request_naming_the_field(
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    body = daily_body()
    del body["inputs"]["orders"][0]["priority"]

    response = send(client, "POST", "/v1/solve", body)

    assert get_failing_items(response) == [
        {"code": "REQUIRED", "pointer": "/inputs/orders/0/priority"}
    ]


def daily_body_with(path: Sequence[str | int], value: object) -> dict[str, Any]:
    """The default day's body with the value at `path` replaced."""
    return with_value_at(daily_body(), path, value)


@pytest.mark.parametrize(
    ("body", "expected"),
    [
        pytest.param(
            daily_body_with(["inputs", "unknown"], 1),
            {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs/unknown"},
            id="unknown property",
        ),
        pytest.param(
            daily_body_with(["seed"], "seven"),
            {"code": "WRONG_TYPE", "pointer": "/seed"},
            id="wrong type",
        ),
        pytest.param(
            daily_body_with(["inputs", "orders", 0, "priority"], 9),
            {"code": "TOO_LARGE", "pointer": "/inputs/orders/0/priority", "params": {"value": 5}},
            id="too large",
        ),
        pytest.param(
            daily_body_with(["inputs", "orders", 0, "weightKilograms"], 0),
            {
                "code": "TOO_SMALL",
                "pointer": "/inputs/orders/0/weightKilograms",
                "params": {"value": 0.0},
            },
            id="too small",
        ),
        pytest.param(
            daily_body_with(["budget"], {"kind": "SOLUTION_LIMIT", "solutions": 0}),
            {"code": "TOO_SMALL", "pointer": "/budget/solutions", "params": {"value": 1}},
            id="under a discriminator",
        ),
        pytest.param(
            daily_body_with(["inputs", "orders", 0, "pin"], {"kind": "TO_VEHICLE"}),
            {"code": "REQUIRED", "pointer": "/inputs/orders/0/pin/vehicleIndex"},
            id="missing under a discriminator",
        ),
        pytest.param(
            daily_body_with(["inputs", "orders", 0, "pin"], {"kind": "NOWHERE"}),
            {"code": "INVALID_VALUE", "pointer": "/inputs/orders/0/pin"},
            id="unknown kind",
        ),
        pytest.param(
            daily_body_with(["inputs", "dayLengthSeconds"], 5),
            {"code": "INVALID_VALUE", "pointer": "/inputs/dayLengthSeconds"},
            id="not one of the values",
        ),
        pytest.param(
            daily_body_with(["inputs", "dayLengthSeconds"], "86400"),
            {"code": "INVALID_VALUE", "pointer": "/inputs/dayLengthSeconds"},
            id="one of the values, as text",
        ),
        pytest.param(
            daily_body_with(["budget"], {"kind": "ITERATION_LIMIT", "iterations": "5"}),
            {"code": "WRONG_TYPE", "pointer": "/budget/iterations"},
            id="an iteration count as text",
        ),
        pytest.param(
            daily_body_with(
                ["inputs", "orders", 0, "pin"], {"kind": "TO_DRIVER", "driverIndex": "0"}
            ),
            {"code": "WRONG_TYPE", "pointer": "/inputs/orders/0/pin/driverIndex"},
            id="a pin's driver as text",
        ),
        pytest.param(
            daily_body_with(["inputs", "a/b~c"], 1),
            {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs/a~1b~0c"},
            id="escaped pointer",
        ),
        pytest.param(
            daily_body_with(["inputs", "k" * 200], 1),
            {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs"},
            id="pointer cut to its ancestor",
        ),
    ],
)
def test_given_a_body_breaking_the_contract_when_posted_then_400_with_the_cores_item_code(
    client: TestClient, body: dict[str, Any], expected: dict[str, Any]
) -> None:
    assert get_failing_items(send(client, "POST", "/v1/solve", body)) == [expected]


@pytest.mark.parametrize(
    ("path", "value"),
    [
        pytest.param(["seed"], "7", id="an integer as text"),
        pytest.param(["seed"], True, id="an integer as a boolean"),
        # JSON Schema counts 7.0 as an integer. The core refuses it too, and never writes one.
        pytest.param(["seed"], 7.0, id="an integer with a decimal point"),
        pytest.param(["budget", "solutions"], "1", id="an integer under a discriminator as text"),
        pytest.param(["inputs", "orders", 0, "priority"], "2", id="a bounded integer as text"),
        pytest.param(["inputs", "orders", 0, "windowStart"], "28800", id="a time as text"),
        pytest.param(["inputs", "orders", 0, "weightKilograms"], "2.5", id="a number as text"),
        pytest.param(["inputs", "orders", 0, "weightKilograms"], True, id="a number as a boolean"),
        pytest.param(["inputs", "travel", "offPeakFactor"], "1", id="a factor as text"),
        pytest.param(["inputs", "orders", 0, "leaveAtDoor"], "no", id="a boolean as a word"),
        pytest.param(["inputs", "orders", 0, "leaveAtDoor"], 0, id="a boolean as a number"),
        pytest.param(["inputs", "breaksReserved"], "false", id="a boolean as text"),
        # Both may be left out, and the contract's optional fields are not nullable.
        pytest.param(["inputs", "orders", 0, "pin"], None, id="an optional pin as null"),
        pytest.param(["inputs", "depots", 0, "hours"], None, id="optional hours as null"),
    ],
)
def test_given_a_value_of_the_wrong_json_type_when_posted_then_400_wrong_type_at_its_pointer(
    client: TestClient, path: list[str | int], value: object
) -> None:
    pointer = "/" + "/".join(str(step) for step in path)

    assert get_failing_items(send(client, "POST", "/v1/solve", daily_body_with(path, value))) == [
        {"code": "WRONG_TYPE", "pointer": pointer}
    ]


def test_given_a_whole_number_for_a_decimal_field_when_posted_then_it_is_solved(
    client: TestClient,
) -> None:
    # JSON has one number type, and the core writes 2 for a weight of 2.0.
    body = with_value_at(daily_body(solver=FAKE), ["inputs", "orders", 0, "weightKilograms"], 2)

    response = send(client, "POST", "/v1/solve", body)

    assert response.status_code == 200, response.text
    assert response.json()["kind"] == "SOLVED"


@pytest.mark.parametrize(
    ("content", "code"),
    [
        pytest.param(b"{not json", "UNREADABLE_BODY", id="not json"),
        pytest.param(b"[1]", "WRONG_TYPE", id="array"),
        pytest.param(b"", "UNREADABLE_BODY", id="empty"),
    ],
)
def test_given_a_body_that_is_no_request_when_posted_then_400_at_the_whole_body(
    client: TestClient, content: bytes, code: str
) -> None:
    response = client.post(
        "/v1/solve",
        content=content,
        headers={"content-type": "application/json", **TRACEPARENT},
    )

    assert get_failing_items(response) == [{"code": code, "pointer": ""}]


def test_given_a_refused_value_when_posted_then_the_answer_never_quotes_it(
    client: TestClient,
) -> None:
    # NFR-19: a refused value may be a customer's place, so only where it failed is sent.
    response = send(
        client, "POST", "/v1/solve", daily_body_with(["seed"], "Herzl St 12, Be'er Sheva")
    )

    assert get_failing_items(response) == [{"code": "WRONG_TYPE", "pointer": "/seed"}]
    assert "Herzl" not in response.text


def test_given_more_than_a_hundred_failures_when_posted_then_the_first_hundred_are_named(
    client: TestClient,
) -> None:
    body = daily_body(orders=[order() for _ in range(101)])
    for each in body["inputs"]["orders"]:
        del each["priority"]

    found = get_failing_items(send(client, "POST", "/v1/solve", body))

    assert len(found) == 100
    assert found[-1] == {"code": "REQUIRED", "pointer": "/inputs/orders/99/priority"}


def test_given_twenty_thousand_failing_items_when_posted_then_the_first_hundred_are_named_at_once(
    client: TestClient,
) -> None:
    body = daily_body()
    body["inputs"].update({f"unknown{index}": 1 for index in range(20_000)})
    started = time.monotonic()

    found = get_failing_items(send(client, "POST", "/v1/solve", body))

    # A generous bound: naming them took over 10 seconds, with every other call waiting, when the
    # work grew with the square of their number.
    assert time.monotonic() - started < 5
    assert len(found) == 100
    assert found[0] == {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs/unknown0"}


def test_given_two_failures_named_alike_when_posted_then_the_item_comes_once(
    client: TestClient,
) -> None:
    # A key too long for a pointer is named by its parent, so both of these are.
    body = daily_body()
    body["inputs"].update({"a" * 200: 1, "b" * 200: 1})

    assert get_failing_items(send(client, "POST", "/v1/solve", body)) == [
        {"code": "UNKNOWN_PROPERTY", "pointer": "/inputs"}
    ]


BUCKET = {"start": 25_200, "end": 32_400, "factor": 1.3}


@pytest.mark.parametrize(
    ("path", "highest", "above"),
    [
        pytest.param(["travel", "offPeakFactor"], 5, 5.01, id="off-peak factor (BR-138)"),
        pytest.param(["travel", "buckets", 0, "factor"], 5, 5.01, id="bucket's factor (BR-138)"),
        pytest.param(["travel", "bufferFraction"], 1, 1.01, id="buffer (BR-138)"),
        pytest.param(["orders", 0, "weightKilograms"], 999_999.99, 1_000_000, id="order's weight"),
        pytest.param(["orders", 0, "volumeLitres"], 9_999_999.99, 10_000_000, id="order's volume"),
        pytest.param(
            ["vehicles", 0, "weightCapacityKilograms"], 999_999.99, 1_000_000, id="weight capacity"
        ),
        pytest.param(
            ["vehicles", 0, "volumeCapacityLitres"], 9_999_999.99, 10_000_000, id="volume capacity"
        ),
    ],
)
def test_given_a_number_at_and_past_its_highest_when_posted_then_only_the_one_past_it_is_refused(
    client: TestClient, path: list[str | int], highest: float, above: float
) -> None:
    def body_with_number(value: float) -> dict[str, Any]:
        body = daily_body(solver=FAKE)
        body["inputs"]["travel"]["buckets"] = [dict(BUCKET)]
        parent: Any = body["inputs"]
        for step in path[:-1]:
            parent = parent[step]
        parent[path[-1]] = value
        return body

    assert send(client, "POST", "/v1/solve", body_with_number(highest)).status_code == 200
    pointer = "/inputs/" + "/".join(str(step) for step in path)
    assert get_failing_items(send(client, "POST", "/v1/solve", body_with_number(above))) == [
        {"code": "TOO_LARGE", "pointer": pointer, "params": {"value": highest}}
    ]


def set_input(body: dict[str, Any], name: str, value: object) -> dict[str, Any]:
    body["inputs"][name] = value
    return body


def test_given_a_third_peak_when_posted_then_refused_as_the_wrong_size(client: TestClient) -> None:
    body = daily_body(solver=FAKE)
    body["inputs"]["travel"]["buckets"] = [
        {"start": hour * 3_600, "end": hour * 3_600 + 60, "factor": 1.3} for hour in (7, 12, 16)
    ]

    assert get_failing_items(send(client, "POST", "/v1/solve", body)) == [
        {"code": "WRONG_SIZE", "pointer": "/inputs/travel/buckets", "params": {"max": 2}}
    ]


@pytest.mark.parametrize(
    ("name", "most", "day"),
    [
        pytest.param(
            "orders",
            200,
            lambda count: daily_body(solver=FAKE, orders=[order() for _ in range(count)]),
            id="orders (NFR-05)",
        ),
        pytest.param(
            "vehicles",
            15,
            lambda count: daily_body(
                solver=FAKE,
                vehicles=[vehicle(driverIndex=index) for index in range(count)],
                drivers=count,
            ),
            id="vehicles (NFR-04)",
        ),
        pytest.param(
            "depots",
            30,
            lambda count: daily_body(solver=FAKE, depots=[{"locationIndex": 0}] * count),
            id="depots",
        ),
        pytest.param(
            "drivers", 100, lambda count: daily_body(solver=FAKE, drivers=count), id="drivers"
        ),
        pytest.param(
            "orderIndexesRemovedByDispatcher",
            200,
            lambda count: set_input(
                daily_body(solver=FAKE, orders=[order() for _ in range(200)]),
                "orderIndexesRemovedByDispatcher",
                list(range(count)),
            ),
            id="removed orders (NFR-05)",
        ),
    ],
)
def test_given_a_list_at_and_past_its_longest_when_posted_then_only_the_one_past_it_is_refused(
    client: TestClient, name: str, most: int, day: Callable[[int], dict[str, Any]]
) -> None:
    assert send(client, "POST", "/v1/solve", day(most)).status_code == 200
    # The limit goes out, and never how many were sent.
    assert get_failing_items(send(client, "POST", "/v1/solve", day(most + 1))) == [
        {"code": "WRONG_SIZE", "pointer": f"/inputs/{name}", "params": {"max": most}}
    ]
