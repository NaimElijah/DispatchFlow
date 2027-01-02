"""The committed demo day's tuning: five routes, one drop, the bad row, the doubtful address."""

import csv
import json
from decimal import Decimal
from pathlib import Path
from typing import Any

from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.outcomes import Solved
from dispatchflow_optimizer.application.ports import SolutionLimit, SolverRegistry
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.drops import Capacity

from dispatchflow_research.generator.csv_file import ENCODING
from dispatchflow_research.generator.demo_day import (
    BAD_PRIORITY,
    DEMO_ORDERS,
    DEMO_SEED,
    DEMO_VEHICLES,
    FIX_FILE,
    FLEET_FILE,
    ORDERS_FILE,
)
from dispatchflow_research.generator.demo_solve import build_daily_request
from dispatchflow_research.generator.fake_esri import normalize_address
from tests.generator.test_demo_day import COMMITTED, COMMITTED_MAPPINGS, read_match_types

SOLUTIONS = 10
"""A small budget with no clock in it, stricter than the demo's 60 seconds: a fleet too tight for
the day fails here first (ADR-184)."""
VALID_PRIORITIES = {"", "1", "2", "3", "4", "5"}
"""BR-53's priorities, and the blank cell that means 3."""


def read_header_and_rows(path: Path) -> tuple[list[str], list[dict[str, str]]]:
    with path.open(encoding=ENCODING, newline="") as file:
        reader = csv.DictReader(file)
        rows = list(reader)
        return list(reader.fieldnames or []), rows


def committed_fleet() -> dict[str, Any]:
    value: dict[str, Any] = json.loads((COMMITTED / FLEET_FILE).read_text(encoding="utf-8"))
    return value


def test_given_the_demo_day_under_a_solution_budget_when_solved_then_5_routes_and_one_order_dropped_for_capacity() -> (  # noqa: E501 (the name states the whole case)
    None
):
    request = build_daily_request(COMMITTED, SolutionLimit(SOLUTIONS), DEMO_SEED)
    solve = Solve(SolverRegistry([OrToolsSolver()]), MonotonicStopwatch())

    outcome = solve.run(request)

    assert isinstance(outcome, Solved)
    assert len([route for route in outcome.solution.routes if route.stops]) == DEMO_VEHICLES
    reasons = list(outcome.drop_reasons.values())
    assert len(reasons) == 1
    assert isinstance(reasons[0], Capacity)


def test_given_the_bad_csv_and_the_fix_file_when_compared_then_the_fix_file_holds_only_the_bad_row_fixed() -> (  # noqa: E501 (the name states the whole case)
    None
):
    bad_header, bad_rows = read_header_and_rows(COMMITTED / ORDERS_FILE)
    fix_header, fix_rows = read_header_and_rows(COMMITTED / FIX_FILE)

    assert fix_header == bad_header
    assert len(bad_rows) == DEMO_ORDERS
    assert all(row["ref"] for row in bad_rows + fix_rows)
    broken = [row for row in bad_rows if row["pri"] not in VALID_PRIORITIES]
    assert [row["pri"] for row in broken] == [str(BAD_PRIORITY)]
    assert len(fix_rows) == 1
    fixed = fix_rows[0]
    assert fixed["pri"] in VALID_PRIORITIES
    assert {k: v for k, v in fixed.items() if k != "pri"} == {
        k: v for k, v in broken[0].items() if k != "pri"
    }


def test_given_the_demo_day_when_its_heaviest_order_is_read_then_it_exceeds_every_vehicles_capacity() -> (  # noqa: E501 (the name states the whole case)
    None
):
    _, rows = read_header_and_rows(COMMITTED / ORDERS_FILE)
    largest = max(Decimal(vehicle["capacityKg"]) for vehicle in committed_fleet()["vehicles"])

    weights = sorted((Decimal(row["kg"]) for row in rows), reverse=True)

    assert weights[0] > largest
    assert weights[1] <= largest


def test_given_the_doubtful_address_when_the_mappings_are_written_then_it_alone_is_a_partial_match() -> (  # noqa: E501 (the name states the whole case)
    None
):
    doubtful = committed_fleet()["typedIn"]["customer"]["address"]

    kinds = read_match_types(COMMITTED_MAPPINGS)

    assert kinds.pop(normalize_address(doubtful)) != "PointAddress"
    assert set(kinds.values()) == {"PointAddress"}
