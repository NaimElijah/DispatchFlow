r"""Solves the committed demo day as the core would ask the optimizer to, from its files.

Research is a primary adapter over the optimizer's application layer, with no HTTP to it and no core
(TS §8). `build_daily_request` builds the `DailyRequest` the core's `DailyRequestMapper` would send
for the day once the bad row's fix and the typed-in order are in:

- the orders of `orders.csv`, the fix file's row in place of the bad one, then the typed-in order;
- the depot, its hours, the vehicles and the roster's drivers of `fleet.json`;
- the core's default planning settings: FR-321's two peaks at 1.3 and off-peak 1.0, FR-227's 10 %
  buffer, no fixed vehicle cost, no departure allowance (ADR-101), and its configured door-window
  rate and breaks flag (ADR-121);
- `matrix.json`'s base durations and distances. `TravelTimeModel` factors and buffers the
  durations (ADR-048).

The matrix's points are the depot, then each order in the CSV's order, then the typed-in order at
the place it really stands. `write_matrix` asks OSRM's `table` service for them by `POST`, the
points in the body (ADR-225), and rounds each value up, as the core does. A matrix whose
points are no longer the day's is refused, so a changed address can't solve on old times. Run
from `src/research`; `matrix` needs OSRM running on the Be'er Sheva extract::

    uv run --locked python -m dispatchflow_research.generator.demo_solve matrix [--osrm URL]
    uv run --locked python -m dispatchflow_research.generator.demo_solve solve [--runs N]

`solve` runs the day under FR-19's 60-second limit with seeds 1 to N and prints each run's routes
and drops, or why it found no plan, for tuning.
It reads neither the day's date, taking it for one with no clock change, nor the `door` column,
which the demo day leaves at `no`. OR-Tools doesn't read the seed, so the clock alone makes the runs
differ.
"""

import argparse
import csv
import json
import math
import urllib.request
from collections import Counter
from collections.abc import Sequence
from datetime import datetime, time
from pathlib import Path
from typing import Any, Final
from urllib.error import HTTPError

from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.outcomes import Failed, Rejected, Solved
from dispatchflow_optimizer.application.ports import Budget, Solver, SolverRegistry, TimeLimit
from dispatchflow_optimizer.application.requests import DailyInputs, DailyRequest
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.factory import DepotSpec, DriverSpec, OrderSpec, VehicleSpec
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel

from dispatchflow_research.generator.csv_file import DEFAULT_PRIORITY, ENCODING, TIME_FORMAT
from dispatchflow_research.generator.demo_day import (
    COMMITTED_DAY,
    DOUBTFUL,
    FIX_FILE,
    FLEET_FILE,
    LF,
    MATRIX_FILE,
    ORDERS_FILE,
    TYPED_IN,
    read_location_entries,
)

SOLVER: Final = "ortools"
DAILY_LIMIT_SECONDS: Final = 60.0
"""FR-19's daily limit, the one the demo's solves run under."""
DAY_SECONDS: Final = 86_400.0
"""The length of a day with no clock change. The solve takes the demo's date to be one."""
PEAKS: Final = ((time(7, 0), time(9, 30)), (time(15, 30), time(18, 30)))
PEAK_FACTOR: Final = 1.3
OFF_PEAK_FACTOR: Final = 1.0
BUFFER: Final = 0.10
DOOR_WINDOW_RATE: Final = 5.0
"""`dispatchflow.solve.door-window-rate`, the core's configured value (BR-120)."""
DEFAULT_OSRM: Final = "http://127.0.0.1:5000"
OSRM_TIMEOUT_SECONDS: Final = 30.0
DEFAULT_RUNS: Final = 10

type Point = tuple[float, float]
"""A latitude and a longitude, in degrees."""


class StaleMatrixError(ValueError):
    """Raised when `matrix.json` was built over other points than the day's."""


def build_daily_request(folder: Path, budget: Budget, seed: int) -> DailyRequest:
    """The day's solve request, as the core would send it once every order is in.

    The orders are the CSV's, with the bad row as the fix file has it, then the typed-in order.

    Args:
        folder: The day's folder, as `demo_day` writes it, with its matrix.
        budget: What ends the search.
        seed: The search's seed.

    Returns:
        The request.

    Raises:
        StaleMatrixError: When the matrix's points are not the day's.
        OSError: When a file can't be read.
        KeyError: When a file lacks a field the day needs.
        ValueError: When a cell can't be read as its number or time.
    """
    fleet = _read_json(folder / FLEET_FILE)
    matrix = _read_json(folder / MATRIX_FILE)
    if [tuple(point) for point in matrix["points"]] != read_day_points(folder):
        raise StaleMatrixError(
            f"{MATRIX_FILE} was built over other points than the day's: write it again"
        )
    rows = _read_orders(folder)
    orders = [*rows, _to_typed_in_order_spec(fleet, len(rows) + 1)]
    depot = fleet["depot"]
    roster = {entry["vehicle"]: index for index, entry in enumerate(fleet["roster"]["entries"])}
    inputs = DailyInputs(
        orders=tuple(orders),
        depots=(
            DepotSpec(
                location=0,
                opens=_parse_time_to_seconds(depot["hours"]["opens"]),
                closes=_parse_time_to_seconds(depot["hours"]["closes"]),
            ),
        ),
        vehicles=tuple(
            VehicleSpec(
                start_depot=0,
                end_depot=0,
                weight_capacity_kg=float(vehicle["capacityKg"]),
                volume_capacity_l=float(vehicle["capacityLitres"]),
                driver=roster[vehicle["name"]],
            )
            for vehicle in fleet["vehicles"]
        ),
        drivers=tuple(
            DriverSpec(
                shift_start=_parse_time_to_seconds(entry["shift"]["start"]),
                shift_end=_parse_time_to_seconds(entry["shift"]["end"]),
            )
            for entry in fleet["roster"]["entries"]
        ),
        durations=_replace_null_with_nan(matrix["durations"]),
        distances=_replace_null_with_nan(matrix["distances"]),
        travel=TravelTimeModel(
            buckets=tuple(
                TravelBucket(start=_to_seconds(s), end=_to_seconds(e), factor=PEAK_FACTOR)
                for s, e in PEAKS
            ),
            off_peak_factor=OFF_PEAK_FACTOR,
            buffer=BUFFER,
        ),
        day_length=DAY_SECONDS,
        fixed_vehicle_cost=0.0,
        door_window_rate=DOOR_WINDOW_RATE,
        breaks_reserved=False,
        departure_allowance=0.0,
    )
    return DailyRequest(inputs=inputs, solver=SOLVER, budget=budget, seed=seed)


def read_day_points(folder: Path) -> list[Point]:
    """The matrix's points: the depot, each CSV order's in its order, then the typed-in place.

    Raises:
        OSError: When a file can't be read.
        KeyError: When a file lacks a field, or the typed-in customer has no place yet: pick the
            doubtful address first.
    """
    fleet = _read_json(folder / FLEET_FILE)
    depot = fleet["depot"]["location"]
    orders = [e for e in read_location_entries(folder) if not e.get(DOUBTFUL, False)]
    place = fleet[TYPED_IN]["customer"]["location"]
    if place is None:
        raise KeyError("the typed-in customer has no place: pick the doubtful address first")
    return [
        (depot["latitude"], depot["longitude"]),
        *((entry["latitude"], entry["longitude"]) for entry in orders),
        (place["latitude"], place["longitude"]),
    ]


def write_matrix(folder: Path, osrm: str) -> None:
    """Asks OSRM's `table` for the day's points and writes `matrix.json`.

    Args:
        folder: The day's folder.
        osrm: OSRM's base URL, on the Be'er Sheva extract.

    Raises:
        OSError: When OSRM can't be reached or a file can't be read or written.
        ValueError: When OSRM refuses the table, or its answer isn't an `Ok` table of the points'
            size.
        KeyError: When the typed-in customer has no place yet, or a file lacks a field.
    """
    points = read_day_points(folder)
    body = json.dumps(
        {
            "coordinates": [[longitude, latitude] for latitude, longitude in points],
            "annotations": ["duration", "distance"],
            "skip_waypoints": True,
        }
    ).encode()
    request = urllib.request.Request(
        f"{osrm.rstrip('/')}/table/v1/driving",
        data=body,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=OSRM_TIMEOUT_SECONDS) as response:
            answer = json.loads(response.read())
    except HTTPError as refusal:
        # OSRM answers a table it refuses with a 400 whose body holds its code, such as `TooBig`.
        raise ValueError(f"OSRM refused the table: {_refusal_code(refusal)}") from refusal
    text = json.dumps(to_matrix_json(points, answer), separators=(",", ":")) + LF
    (folder / MATRIX_FILE).write_text(text, encoding="utf-8", newline=LF)


def to_matrix_json(points: Sequence[Point], answer: dict[str, Any]) -> dict[str, Any]:
    """`matrix.json`'s content from OSRM's `table` answer over the points.

    Each value is rounded up to a whole second or metre, as the core rounds OSRM's, and
    `null`, no road, is kept, for `build_daily_request` to read as NaN.

    Args:
        points: The points OSRM was asked about, in order.
        answer: OSRM's answer, parsed.

    Raises:
        ValueError: When the answer isn't an `Ok` table of the points' size, naming no point.
    """
    if answer.get("code") != "Ok":
        raise ValueError(f"OSRM answered {answer.get('code')!r}, not a table")
    square = [len(points)] * len(points)
    tables: dict[str, list[list[float | None]]] = {}
    for name in ("durations", "distances"):
        table = answer.get(name)
        if not isinstance(table, list) or [len(row) for row in table] != square:
            raise ValueError(f"OSRM's {name} aren't {len(points)} points square")
        tables[name] = table
    return {
        "points": [list(point) for point in points],
        "durations": _rounded_up(tables["durations"]),
        "distances": _rounded_up(tables["distances"]),
    }


def main(
    arguments: Sequence[str] | None = None,
    budget: Budget | None = None,
    solver: Solver | None = None,
) -> None:
    """Writes the matrix, or solves the day and prints each run's routes and drops.

    Args:
        arguments: The command line; `sys.argv`'s when None.
        budget: What ends each search; FR-19's daily limit when None. A test passes a short one.
        solver: What searches; OR-Tools when None.

    Raises:
        SystemExit: When an argument is missing or malformed, or a solve found no plan.
        OSError: When OSRM can't be reached or a file can't be read or written.
        StaleMatrixError: When the matrix's points are not the day's.
        ValueError: When OSRM refuses the table or answers something else, or a cell can't be read.
        KeyError: When the typed-in customer has no place yet, or a file lacks a field.
    """
    parsed = _parser().parse_args(arguments)
    if parsed.command == "matrix":
        write_matrix(parsed.day, parsed.osrm)
        print(f"wrote {parsed.day / MATRIX_FILE} over {len(read_day_points(parsed.day))} points")
        return
    solve = Solve(SolverRegistry([solver or OrToolsSolver()]), MonotonicStopwatch())
    limit = budget or TimeLimit(DAILY_LIMIT_SECONDS)
    unsolved = 0
    for seed in range(1, parsed.runs + 1):
        outcome = solve.run(build_daily_request(parsed.day, limit, seed))
        if not isinstance(outcome, Solved):
            unsolved += 1
            print(f"seed {seed}: {_reason_of(outcome)}")
            continue
        routes = sum(1 for route in outcome.solution.routes if route.stops)
        drops = Counter(type(reason).__name__ for reason in outcome.drop_reasons.values())
        print(
            f"seed {seed}: {routes} routes, drops {dict(drops)}, "
            f"{outcome.stats.search_seconds:.1f} s"
        )
    if unsolved:
        raise SystemExit(f"{unsolved} of {parsed.runs} solves found no plan")


def _reason_of(outcome: Rejected | Failed) -> str:
    """Why a solve found no plan: the solver's failure, or the rules the validator found broken."""
    if isinstance(outcome, Failed):
        return f"failed, {outcome.kind}: {outcome.error}"
    return f"rejected by the validator: {', '.join(sorted(outcome.report.broken_rules()))}"


def _refusal_code(refusal: HTTPError) -> str:
    """The code in OSRM's refusal, or the HTTP status when its body holds none."""
    try:
        return str(json.loads(refusal.read())["code"])
    except ValueError, KeyError, TypeError:
        return f"HTTP {refusal.code}"


def _read_orders(folder: Path) -> list[OrderSpec]:
    """The CSV's orders, the fix file's row in place of the bad one, located from 1 on."""
    fixes = {row["ref"]: row for row in _read_csv_rows(folder / FIX_FILE)}
    return [
        _to_order_spec(fixes.get(row["ref"], row), location)
        for location, row in enumerate(_read_csv_rows(folder / ORDERS_FILE), 1)
    ]


def _to_order_spec(row: dict[str, str], location: int) -> OrderSpec:
    return OrderSpec(
        location=location,
        weight_kg=float(row["kg"]),
        volume_l=float(row["litres"]),
        service_s=int(row["min"]) * 60.0,
        window_start=_parse_time_to_seconds(row["from"]),
        window_end=_parse_time_to_seconds(row["to"]),
        priority=int(row["pri"] or DEFAULT_PRIORITY),
    )


def _to_typed_in_order_spec(fleet: dict[str, Any], location: int) -> OrderSpec:
    """The typed-in order, at the matrix's last point."""
    order = fleet[TYPED_IN]["order"]
    return OrderSpec(
        location=location,
        weight_kg=float(order["weightKg"]),
        volume_l=float(order["volumeLitres"]),
        service_s=order["serviceMinutes"] * 60.0,
        window_start=_parse_time_to_seconds(order["window"]["start"]),
        window_end=_parse_time_to_seconds(order["window"]["end"]),
        priority=order["priority"],
    )


def _read_csv_rows(path: Path) -> list[dict[str, str]]:
    with path.open(encoding=ENCODING, newline="") as file:
        return list(csv.DictReader(file))


def _read_json(path: Path) -> dict[str, Any]:
    value: dict[str, Any] = json.loads(path.read_text(encoding="utf-8"))
    return value


def _parse_time_to_seconds(text: str) -> float:
    return _to_seconds(datetime.strptime(text, TIME_FORMAT).time())


def _to_seconds(moment: time) -> float:
    return float(moment.hour * 3600 + moment.minute * 60)


def _replace_null_with_nan(rows: list[list[int | None]]) -> list[list[float]]:
    """OSRM's `null`, no road, as the NaN the optimizer reads it as."""
    return [[math.nan if value is None else float(value) for value in row] for row in rows]


def _rounded_up(rows: list[list[float | None]]) -> list[list[int | None]]:
    """Each value up to a whole second or metre, as the core rounds OSRM's."""
    return [[None if value is None else math.ceil(value) for value in row] for row in rows]


def _parse_run_count(text: str) -> int:
    """The number of solves, at least one, since no run at all would pass for a success."""
    runs = int(text)
    if runs < 1:
        raise argparse.ArgumentTypeError(f"must be 1 or more, but is {text}")
    return runs


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m dispatchflow_research.generator.demo_solve",
        description="Write the demo day's OSRM matrix, or solve the day for tuning.",
    )
    parser.add_argument("command", choices=("matrix", "solve"))
    parser.add_argument(
        "--day", type=Path, default=COMMITTED_DAY, help="the day's folder; demo/ by default"
    )
    parser.add_argument("--osrm", default=DEFAULT_OSRM, help=f"OSRM's URL; {DEFAULT_OSRM}")
    parser.add_argument(
        "--runs",
        type=_parse_run_count,
        default=DEFAULT_RUNS,
        help=f"solves, seeds 1 to N; {DEFAULT_RUNS}",
    )
    return parser


if __name__ == "__main__":
    main()
