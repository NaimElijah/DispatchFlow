"""`POST /v1/solve` against its contract, from the optimizer's side (NFR-162, ADR-006).

Every example comes from the contract itself, so one added there is covered here as it is. The
core's side is `OptimizationApiExamplesTest`.
"""

import json
from collections.abc import Iterator
from pathlib import Path
from typing import Any, Final

import pytest
import yaml
from fastapi.testclient import TestClient
from pydantic import BaseModel

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from tests.adapters.inbound.http.clients import loaded_client
from tests.adapters.inbound.http.solve_bodies import daily_body
from tests.adapters.inbound.worker.targets import clockless_worker

REPOSITORY: Final = Path(__file__).resolve().parents[7]
CONTRACT: Final[dict[str, Any]] = yaml.safe_load(
    (REPOSITORY / "contracts/optimization-api/v1/openapi.yaml").read_text(encoding="utf-8")
)
SOLVE: Final[dict[str, Any]] = CONTRACT["paths"]["/v1/solve"]["post"]


def examples_of(media: dict[str, Any]) -> dict[str, Any]:
    """A body's examples by name; OpenAPI gives it either named ones or a single unnamed one."""
    named = {name: example["value"] for name, example in media.get("examples", {}).items()}
    return named | ({"example": media["example"]} if "example" in media else {})


def component_name(reference: str) -> str:
    return reference.rpartition("/")[2]


def request_examples() -> list[Any]:
    body = SOLVE["requestBody"]["content"]["application/json"]
    return [pytest.param(example, id=name) for name, example in examples_of(body).items()]


def answer_examples() -> list[Any]:
    """Each example of each status, with the generated model of the schema the contract names."""
    cases = []
    for status, answer in SOLVE["responses"].items():
        if "$ref" in answer:
            answer = CONTRACT["components"]["responses"][component_name(answer["$ref"])]
        for media in answer["content"].values():
            model = getattr(api, component_name(media["schema"]["$ref"]))
            for name, example in examples_of(media).items():
                cases.append(pytest.param(model, example, id=f"{status}-{name}"))
    return cases


@pytest.fixture(scope="module")
def client() -> Iterator[TestClient]:
    with loaded_client(clockless_worker) as loaded:
        yield loaded


@pytest.mark.parametrize("example", request_examples())
def test_given_the_contracts_request_example_when_posted_then_it_is_solved(
    client: TestClient, example: dict[str, Any]
) -> None:
    response = client.post("/v1/solve", json=example)

    assert response.status_code == 200, response.text
    answer = response.json()
    assert answer["kind"] == "SOLVED", answer
    ran_as = {key: answer["stats"][key] for key in ("solver", "seed", "budget")}
    assert ran_as == {key: example[key] for key in ran_as}
    served = [stop["orderIndex"] for route in answer["routes"] for stop in route["stops"]]
    dropped = [drop["orderIndex"] for drop in answer["drops"]]
    assert sorted(served + dropped) == list(range(len(example["inputs"]["orders"])))


@pytest.mark.parametrize(("model", "example"), answer_examples())
def test_given_each_answer_example_of_the_contract_when_read_and_written_then_it_is_the_same(
    model: type[BaseModel], example: dict[str, Any]
) -> None:
    read = model.model_validate_json(json.dumps(example))

    # Written as the app writes an answer: under the contract's names, without what was not set.
    assert json.loads(read.model_dump_json(by_alias=True, exclude_unset=True)) == example


@pytest.mark.parametrize(
    ("status", "refused"),
    [
        pytest.param("400", {"budget": {"kind": "TIME_LIMIT", "seconds": 0}}, id="400"),
        pytest.param("422", {"solver": "gurobi"}, id="422"),
    ],
)
def test_given_the_request_a_problem_example_answers_when_posted_then_the_answer_is_that_example(
    client: TestClient, status: str, refused: dict[str, Any]
) -> None:
    # The service builds its problems without the generated model, so this reads what it sends.
    example = SOLVE["responses"][status]["content"]["application/problem+json"]["example"]
    headers = {"traceparent": f"00-{example['traceId']}-00f067aa0ba902b7-01"}

    response = client.post("/v1/solve", json=daily_body() | refused, headers=headers)

    assert response.status_code == int(status)
    assert response.json() == example
