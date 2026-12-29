import json
import math
import shutil
from pathlib import Path

import numpy as np
import pytest
from dispatchflow_optimizer.application.ports import SolutionLimit

from dispatchflow_research.generator.demo_day import BAD_ORDER, DEMO_ORDERS, MATRIX_FILE
from dispatchflow_research.generator.demo_solve import (
    StaleMatrixError,
    daily_request,
    matrix_of,
    points_of,
)
from tests.generator.test_demo_day import COMMITTED

POINTS = [(31.25, 34.79), (31.26, 34.80), (31.27, 34.81)]
ANSWER = {
    "code": "Ok",
    "durations": [[0, 61.2, None], [60.0, 0, 90.01], [None, 88.9, 0]],
    "distances": [[0, 400.5, None], [399.0, 0, 700.2], [None, 690.0, 0]],
}


def test_given_osrm_values_when_mapped_then_each_is_rounded_up_and_no_road_stays_null() -> None:
    matrix = matrix_of(POINTS, ANSWER)

    assert matrix["points"] == [list(point) for point in POINTS]
    assert matrix["durations"] == [[0, 62, None], [60, 0, 91], [None, 89, 0]]
    assert matrix["distances"] == [[0, 401, None], [399, 0, 701], [None, 690, 0]]


@pytest.mark.parametrize(
    "answer",
    [
        {**ANSWER, "code": "NoTable"},
        {**ANSWER, "durations": [[0, 1], [1, 0]]},
        {k: v for k, v in ANSWER.items() if k != "distances"},
    ],
)
def test_given_an_answer_that_is_no_table_of_the_points_when_mapped_then_refused(
    answer: dict[str, object],
) -> None:
    with pytest.raises(ValueError, match="OSRM"):
        matrix_of(POINTS, answer)


def test_given_the_committed_day_when_its_points_are_read_then_depot_orders_then_typed_in() -> None:
    fleet = json.loads((COMMITTED / "fleet.json").read_text(encoding="utf-8"))

    points = points_of(COMMITTED)

    depot, place = fleet["depot"]["location"], fleet["typedIn"]["customer"]["location"]
    assert len(points) == DEMO_ORDERS + 2
    assert points[0] == (depot["latitude"], depot["longitude"])
    assert points[-1] == (place["latitude"], place["longitude"])


def test_given_a_matrix_over_other_points_when_the_request_is_built_then_refused(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    points = points_of(day)
    moved = [(points[0][0] + 0.001, points[0][1]), *points[1:]]
    size = len(points)
    square = [[0] * size for _ in range(size)]
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": moved, "durations": square, "distances": square}), encoding="utf-8"
    )

    with pytest.raises(StaleMatrixError):
        daily_request(day, SolutionLimit(1), 1)


def test_given_a_matrix_with_no_road_when_the_request_is_built_then_nan_where_osrm_said_null(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    size = len(points_of(day))
    square: list[list[int | None]] = [
        [0 if i == j else 60 for j in range(size)] for i in range(size)
    ]
    square[1][2] = None
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": points_of(day), "durations": square, "distances": square}),
        encoding="utf-8",
    )

    inputs = daily_request(day, SolutionLimit(1), 1).inputs

    durations, distances = np.asarray(inputs.durations), np.asarray(inputs.distances)
    assert math.isnan(durations[1, 2])
    assert math.isnan(distances[1, 2])
    assert durations[2, 1] == 60
    assert len(inputs.orders) == DEMO_ORDERS + 1


def test_given_the_bad_row_and_its_fix_when_the_request_is_built_then_the_fixed_priority_is_sent(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    size = len(points_of(day))
    square = [[0 if i == j else 60 for j in range(size)] for i in range(size)]
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": points_of(day), "durations": square, "distances": square}),
        encoding="utf-8",
    )
    bad = int(BAD_ORDER.rsplit("-", 1)[1]) - 1

    orders = daily_request(day, SolutionLimit(1), 1).inputs.orders

    assert orders[bad].priority == 2
    assert {order.priority for order in orders} <= {1, 2, 3, 4, 5}
