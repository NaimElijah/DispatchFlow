"""`demo_solve` fetches the demo day's road matrix from OSRM and solves the day over it.

A fake OSRM on a loopback port stands in for the real one.
"""

import json
import math
import shutil
import threading
from collections.abc import Iterator
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from typing import Any

import numpy as np
import pytest
from dispatchflow_optimizer.application.ports import (
    Budget,
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
)
from dispatchflow_optimizer.domain.factory import DepotSpec, DriverSpec, OrderSpec, VehicleSpec
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Solution
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel

from dispatchflow_research.generator import demo_solve
from dispatchflow_research.generator.demo_day import BAD_ORDER, DEMO_ORDERS, MATRIX_FILE
from dispatchflow_research.generator.demo_solve import (
    StaleMatrixError,
    build_daily_request,
    read_day_points,
    to_matrix_json,
)
from tests.generator.test_demo_day import COMMITTED

POINTS = [(31.25, 34.79), (31.26, 34.80), (31.27, 34.81)]
ANSWER = {
    "code": "Ok",
    "durations": [[0, 61.2, None], [60.0, 0, 90.01], [None, 88.9, 0]],
    "distances": [[0, 400.5, None], [399.0, 0, 700.2], [None, 690.0, 0]],
}


def test_given_osrm_values_when_mapped_then_each_is_rounded_up_and_no_road_stays_null() -> None:
    matrix = to_matrix_json(POINTS, ANSWER)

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
        to_matrix_json(POINTS, answer)


def test_given_the_committed_day_when_its_points_are_read_then_depot_orders_then_typed_in() -> None:
    fleet = json.loads((COMMITTED / "fleet.json").read_text(encoding="utf-8"))

    points = read_day_points(COMMITTED)

    depot, place = fleet["depot"]["location"], fleet["typedIn"]["customer"]["location"]
    assert len(points) == DEMO_ORDERS + 2
    assert points[0] == (depot["latitude"], depot["longitude"])
    assert points[-1] == (place["latitude"], place["longitude"])


def test_given_a_matrix_over_other_points_when_the_request_is_built_then_refused(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    points = read_day_points(day)
    moved = [(points[0][0] + 0.001, points[0][1]), *points[1:]]
    size = len(points)
    square = [[0] * size for _ in range(size)]
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": moved, "durations": square, "distances": square}), encoding="utf-8"
    )

    with pytest.raises(StaleMatrixError):
        build_daily_request(day, SolutionLimit(1), 1)


def test_given_a_matrix_with_no_road_when_the_request_is_built_then_nan_where_osrm_said_null(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    size = len(read_day_points(day))
    square: list[list[int | None]] = [
        [0 if i == j else 60 for j in range(size)] for i in range(size)
    ]
    square[1][2] = None
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": read_day_points(day), "durations": square, "distances": square}),
        encoding="utf-8",
    )

    inputs = build_daily_request(day, SolutionLimit(1), 1).inputs

    durations, distances = np.asarray(inputs.durations), np.asarray(inputs.distances)
    assert math.isnan(durations[1, 2])
    assert math.isnan(distances[1, 2])
    assert durations[2, 1] == 60
    assert len(inputs.orders) == DEMO_ORDERS + 1


def test_given_the_bad_row_and_its_fix_when_the_request_is_built_then_the_fixed_priority_is_sent(
    tmp_path: Path,
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    size = len(read_day_points(day))
    square = [[0 if i == j else 60 for j in range(size)] for i in range(size)]
    (day / MATRIX_FILE).write_text(
        json.dumps({"points": read_day_points(day), "durations": square, "distances": square}),
        encoding="utf-8",
    )
    bad = int(BAD_ORDER.rsplit("-", 1)[1]) - 1

    orders = build_daily_request(day, SolutionLimit(1), 1).inputs.orders

    assert orders[bad].priority == 2
    assert {order.priority for order in orders} <= {1, 2, 3, 4, 5}


def test_given_the_committed_day_when_the_request_is_built_then_each_part_is_as_the_files_say() -> (
    None
):
    inputs = build_daily_request(COMMITTED, SolutionLimit(1), 1).inputs

    assert inputs.orders[0] == OrderSpec(
        location=1, weight_kg=9.24, volume_l=16.6, service_s=300.0,
        window_start=43_200.0, window_end=57_600.0, priority=3,
    )  # fmt: skip
    assert inputs.orders[-1] == OrderSpec(
        location=61, weight_kg=18.5, volume_l=30.0, service_s=360.0,
        window_start=43_200.0, window_end=57_600.0, priority=3,
    )  # fmt: skip
    assert inputs.orders[16].priority == 3  # SYN-179-0017's cell is blank (BR-53)
    assert [order.location for order in inputs.orders] == list(range(1, DEMO_ORDERS + 2))
    assert inputs.depots == (DepotSpec(location=0, opens=25_200.0, closes=75_600.0),)
    assert inputs.vehicles == tuple(VehicleSpec(0, 0, 190.0, 390.0, n) for n in range(5))
    assert inputs.drivers == (DriverSpec(25_200.0, 75_600.0),) * 5


def test_given_the_committed_day_when_the_request_is_built_then_it_has_the_cores_defaults() -> None:
    inputs = build_daily_request(COMMITTED, SolutionLimit(1), 1).inputs

    assert inputs.travel == TravelTimeModel(
        buckets=(
            TravelBucket(start=25_200.0, end=34_200.0, factor=1.3),
            TravelBucket(start=55_800.0, end=66_600.0, factor=1.3),
        ),
        off_peak_factor=1.0,
        buffer=0.10,
    )
    assert inputs.day_length == 86_400.0
    assert inputs.fixed_vehicle_cost == 0.0
    assert inputs.door_window_rate == 5.0
    assert inputs.breaks_reserved is False
    assert inputs.departure_allowance == 0.0


def test_given_the_committed_matrix_when_read_then_every_pair_has_a_road() -> None:
    matrix = json.loads((COMMITTED / MATRIX_FILE).read_text(encoding="utf-8"))
    size = DEMO_ORDERS + 2

    for name in ("durations", "distances"):
        table = matrix[name]
        assert [len(row) for row in table] == [size] * size
        for i, row in enumerate(table):
            for j, value in enumerate(row):
                assert isinstance(value, int), (name, i, j)
                assert value == 0 if i == j else value > 0, (name, i, j)


class FakeOsrm(HTTPServer):
    """OSRM's `table` over a loopback port: 60 between any two points, and the last request."""

    path: str = ""
    body: dict[str, Any]
    refusal: str | None = None
    """The code it refuses every table with, when set."""


class _Table(BaseHTTPRequestHandler):
    server: FakeOsrm

    def do_POST(self) -> None:
        self.server.path = self.path
        self.server.body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if self.server.refusal is not None:
            self._answer(400, {"code": self.server.refusal})
            return
        size = len(self.server.body["coordinates"])
        table = [[0 if i == j else 60 for j in range(size)] for i in range(size)]
        self._answer(200, {"code": "Ok", "durations": table, "distances": table})

    def _answer(self, status: int, content: dict[str, Any]) -> None:
        answer = json.dumps(content).encode()
        self.send_response(status)
        self.send_header("Content-Length", str(len(answer)))
        self.end_headers()
        self.wfile.write(answer)

    def log_message(self, format: str, *args: object) -> None:
        pass


@pytest.fixture
def osrm() -> Iterator[FakeOsrm]:
    with FakeOsrm(("127.0.0.1", 0), _Table) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        yield server
        server.shutdown()
        thread.join()


def test_given_osrm_when_the_matrix_is_written_then_it_was_asked_lon_lat_and_the_day_solves_on_it(
    osrm: FakeOsrm, tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    (day / MATRIX_FILE).unlink()

    demo_solve.main(
        ["matrix", "--day", str(day), "--osrm", f"http://127.0.0.1:{osrm.server_port}/"]
    )

    assert osrm.path == "/table/v1/driving"
    assert osrm.body["coordinates"] == [[lon, lat] for lat, lon in read_day_points(COMMITTED)]
    assert osrm.body["annotations"] == ["duration", "distance"]
    assert np.asarray(build_daily_request(day, SolutionLimit(1), 1).inputs.durations)[1, 2] == 60
    assert (day / MATRIX_FILE).read_bytes().endswith(b"}\n")
    assert "over 62 points" in capsys.readouterr().out


class StuckSolver:
    """A solver that finds nothing before its budget ends the search."""

    name = "ortools"
    version = "0"

    def solve(
        self, problem: Problem, start: Solution | None, budget: Budget, seed: int
    ) -> SearchResult:
        raise SearchFailedError(SearchFailure.NO_SOLUTION_WITHIN_BUDGET, "ortools found nothing")


def test_given_the_committed_day_when_solved_twice_then_each_runs_routes_and_drops_are_printed(
    capsys: pytest.CaptureFixture[str],
) -> None:
    demo_solve.main(["solve", "--runs", "2"], budget=SolutionLimit(1))

    lines = capsys.readouterr().out.splitlines()
    assert [line.rsplit(",", 1)[0] for line in lines] == [
        "seed 1: 5 routes, drops {'Capacity': 1}",
        "seed 2: 5 routes, drops {'Capacity': 1}",
    ]


def test_given_a_solver_that_finds_no_plan_when_solved_then_each_run_says_why_and_it_exits_non_zero(
    capsys: pytest.CaptureFixture[str],
) -> None:
    with pytest.raises(SystemExit, match="2 of 2 solves found no plan"):
        demo_solve.main(["solve", "--runs", "2"], solver=StuckSolver())

    assert capsys.readouterr().out.splitlines() == [
        f"seed {seed}: failed, NO_SOLUTION_WITHIN_BUDGET: ortools found nothing" for seed in (1, 2)
    ]


@pytest.mark.parametrize("runs", ["0", "-3", "two"])
def test_given_no_run_to_make_when_solved_then_refused(
    capsys: pytest.CaptureFixture[str], runs: str
) -> None:
    with pytest.raises(SystemExit):
        demo_solve.main(["solve", f"--runs={runs}"], budget=SolutionLimit(1))

    assert "--runs" in capsys.readouterr().err


def test_given_osrm_refuses_the_table_when_the_matrix_is_written_then_its_code_is_named(
    osrm: FakeOsrm, tmp_path: Path
) -> None:
    day = shutil.copytree(COMMITTED, tmp_path / "day")
    before = (day / MATRIX_FILE).read_bytes()
    osrm.refusal = "TooBig"

    with pytest.raises(ValueError, match="TooBig"):
        demo_solve.main(
            ["matrix", "--day", str(day), "--osrm", f"http://127.0.0.1:{osrm.server_port}"]
        )

    assert (day / MATRIX_FILE).read_bytes() == before
