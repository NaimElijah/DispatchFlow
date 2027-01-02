"""`POST /v1/solve` against its contract, from the optimizer's side (NFR-162, ADR-006).

Every example comes from the contract itself, so a new one is covered with no change here. Only an
example of a new problem code needs a change: the request that makes the service send it, in
`PROVOKING_CHANGES`. The core's side is `OptimizationApiExamplesTest`.
"""

import json
from collections.abc import Iterable, Iterator
from pathlib import Path
from typing import Any, Final, NamedTuple

import pytest
import yaml
from fastapi.testclient import TestClient
from pydantic import BaseModel

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from tests.adapters.inbound.http.clients import loaded_client
from tests.adapters.inbound.http.solve_bodies import daily_body, with_value_at
from tests.adapters.inbound.worker.targets import worker_without_time_limits

REPOSITORY: Final = Path(__file__).resolve().parents[7]
CONTRACT: Final[dict[str, Any]] = yaml.safe_load(
    (REPOSITORY / "contracts/optimization-api/v1/openapi.yaml").read_text(encoding="utf-8")
)
SOLVE: Final[dict[str, Any]] = CONTRACT["paths"]["/v1/solve"]["post"]
PROBLEM_JSON: Final = "application/problem+json"

PROVOKING_CHANGES: Final[dict[str, dict[str, Any]]] = {
    "INVALID_REQUEST": {"budget": {"kind": "TIME_LIMIT", "seconds": 0}},
    "UNKNOWN_SOLVER": {"solver": "gurobi"},
}
"""By a problem example's code, the change to the default day that makes the service send it."""


class Example(NamedTuple):
    id: str
    status: str
    media_type: str
    model: type[BaseModel]
    body: dict[str, Any]


def component_name(reference: str) -> str:
    return reference.rpartition("/")[2]


def examples_in(message: dict[str, Any], status: str) -> Iterator[Example]:
    """Yields a request's or an answer's examples, each with the generated model of its schema."""
    for media_type, media in message["content"].items():
        model = getattr(api, component_name(media["schema"]["$ref"]))
        # OpenAPI gives a body either `examples`, each under its name, or a single `example`.
        bodies = {name: example["value"] for name, example in media.get("examples", {}).items()}
        if "example" in media:
            bodies["example"] = media["example"]
        for name, body in bodies.items():
            yield Example(f"{status}-{name}", status, media_type, model, body)


def answer_examples() -> Iterator[Example]:
    for status, answer in SOLVE["responses"].items():
        if "$ref" in answer:
            answer = CONTRACT["components"]["responses"][component_name(answer["$ref"])]
        yield from examples_in(answer, status)


def parts_in(node: object, path: tuple[str | int, ...] = ()) -> Iterator[tuple[Any, object]]:
    """Yields every object, array and value inside a JSON document, with the path to it."""
    children: Iterable[tuple[str | int, object]] = ()
    if isinstance(node, dict):
        children = node.items()
    elif isinstance(node, list):
        children = enumerate(node)
    for step, child in children:
        yield (*path, step), child
        yield from parts_in(child, (*path, step))


def expected_pointer(path: tuple[str | int, ...]) -> str:
    """Returns where a 400 points for a bad part; for an unknown kind, the object that names it."""
    steps = path[:-1] if path[-1] == "kind" else path
    return "/" + "/".join(str(step) for step in steps)


REQUESTS: Final = list(examples_in(SOLVE["requestBody"], "request"))
ANSWERS: Final = list(answer_examples())
OUTCOMES: Final = [answer for answer in ANSWERS if answer.status == "200"]
PROBLEMS: Final = [answer for answer in ANSWERS if answer.media_type == PROBLEM_JSON]


@pytest.fixture(scope="module")
def client() -> Iterator[TestClient]:
    with loaded_client(worker_without_time_limits) as loaded:
        yield loaded


def test_given_the_contracts_answer_examples_when_listed_then_each_outcome_kind_has_one() -> None:
    kinds = CONTRACT["components"]["schemas"]["SolveOutcome"]["discriminator"]["mapping"]

    assert {outcome.body["kind"] for outcome in OUTCOMES} == set(kinds)


@pytest.mark.parametrize(
    ("model", "body"),
    [pytest.param(example.model, example.body, id=example.id) for example in REQUESTS + ANSWERS],
)
def test_given_each_example_of_the_contract_when_read_and_written_then_it_is_the_same(
    model: type[BaseModel], body: dict[str, Any]
) -> None:
    read = model.model_validate_json(json.dumps(body))

    # Under the contract's names and without what was not set, as the app writes an outcome.
    assert json.loads(read.model_dump_json(by_alias=True, exclude_unset=True)) == body


@pytest.mark.parametrize(
    "body", [pytest.param(request.body, id=request.id) for request in REQUESTS]
)
def test_given_the_contracts_request_example_when_posted_then_it_is_solved(
    client: TestClient, body: dict[str, Any]
) -> None:
    response = client.post("/v1/solve", json=body)

    assert response.status_code == 200, response.text
    answer = response.json()
    assert answer["kind"] == "SOLVED", answer
    ran_as = {key: answer["stats"][key] for key in ("solver", "seed", "budget")}
    assert ran_as == {key: body[key] for key in ran_as}
    served = [stop["orderIndex"] for route in answer["routes"] for stop in route["stops"]]
    dropped = [drop["orderIndex"] for drop in answer["drops"]]
    assert sorted(served + dropped) == list(range(len(body["inputs"]["orders"])))


@pytest.mark.parametrize(
    ("body", "path", "value"),
    [
        pytest.param(request.body, path, value, id="/".join((request.id, *map(str, path))))
        for request in REQUESTS
        for path, value in parts_in(request.body)
        if not isinstance(value, dict | list)
    ],
)
def test_given_a_value_of_the_request_example_sent_as_another_type_when_posted_then_400_at_it(
    client: TestClient, body: dict[str, Any], path: tuple[str | int, ...], value: object
) -> None:
    # A text as a number, and anything else as its own JSON in quotes, such as "45" or "false",
    # which a lenient reader converts back.
    other_type = 0 if isinstance(value, str) else json.dumps(value)

    response = client.post("/v1/solve", json=with_value_at(body, path, other_type))

    assert response.status_code == 400, response.text
    assert [item["pointer"] for item in response.json()["errors"]] == [expected_pointer(path)]


@pytest.mark.parametrize(
    ("body", "path"),
    [
        pytest.param(request.body, path, id="/".join((request.id, *map(str, path))))
        for request in REQUESTS
        for path, _ in parts_in(request.body)
        # The one field the contract lets be null: a place with no coordinates.
        if path[-1] != "locationIndex"
    ],
)
def test_given_a_part_of_the_request_example_sent_as_null_when_posted_then_400_at_it(
    client: TestClient, body: dict[str, Any], path: tuple[str | int, ...]
) -> None:
    response = client.post("/v1/solve", json=with_value_at(body, path, None))

    assert response.status_code == 400, response.text
    assert [item["pointer"] for item in response.json()["errors"]] == [expected_pointer(path)]


@pytest.mark.parametrize(
    ("change", "problem"),
    [
        pytest.param(PROVOKING_CHANGES[problem.body["code"]], problem, id=problem.id)
        for problem in PROBLEMS
    ],
)
def test_given_the_request_a_problem_example_answers_when_posted_then_the_answer_is_that_example(
    client: TestClient, change: dict[str, Any], problem: Example
) -> None:
    # The service builds its problems without the generated models, so this reads what it sends.
    headers = {"traceparent": f"00-{problem.body['traceId']}-00f067aa0ba902b7-01"}

    response = client.post("/v1/solve", json=daily_body() | change, headers=headers)

    assert str(response.status_code) == problem.status
    assert response.headers["content-type"] == problem.media_type
    assert response.json() == problem.body
