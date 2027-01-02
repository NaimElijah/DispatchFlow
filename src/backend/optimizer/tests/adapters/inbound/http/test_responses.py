"""`to_contract_outcome`'s answer for outcomes that the tests set up by hand.

Each value is distinct, so a swap shows.
"""

import dataclasses

import pytest

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.adapters.inbound.http.responses import (
    NotFiniteError,
    to_contract_outcome,
)
from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.application.outcomes import Rejected, Solved, SolveOutcome, SolveStats
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SolutionLimit,
    SolverRegistry,
    TimeLimit,
)
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.drops import (
    Capacity,
    DepotHours,
    Displaced,
    DropReason,
    MissingLocation,
    NoVehicleAvailable,
    PinNotHonoured,
    RemovedByDispatcher,
    Shift,
    TimeWindow,
    UnreachableLocation,
)
from dispatchflow_optimizer.domain.feasibility import Violation
from dispatchflow_optimizer.domain.objective import Cost
from dispatchflow_optimizer.domain.problem import Pin
from dispatchflow_optimizer.domain.rules import RuleId
from tests.adapters.inbound.http.solve_bodies import daily_body
from tests.application.fakes import FAKE, FakeSolver, serving


@pytest.fixture(scope="module")
def solved() -> Solved:
    request = to_daily_request(api.DailyRequest.model_validate(daily_body(solver=FAKE)))
    outcome = Solve(SolverRegistry([FakeSolver(serving(0))]), MonotonicStopwatch()).run(request)
    assert isinstance(outcome, Solved)
    return outcome


def to_answer_json(outcome: SolveOutcome) -> dict[str, object]:
    answered: dict[str, object] = to_contract_outcome(outcome).model_dump(
        mode="json", by_alias=True, exclude_unset=True
    )
    return answered


@pytest.mark.parametrize(
    ("reason", "expected"),
    [
        (MissingLocation(), {"kind": "MISSING_LOCATION"}),
        (NoVehicleAvailable(), {"kind": "NO_VEHICLE_AVAILABLE"}),
        (UnreachableLocation(), {"kind": "UNREACHABLE_LOCATION"}),
        (RemovedByDispatcher(), {"kind": "REMOVED_BY_DISPATCHER"}),
        (
            PinNotHonoured(pin=Pin(vehicle=3), target_out=True),
            {
                "kind": "PIN_NOT_HONOURED",
                "pin": {"kind": "TO_VEHICLE", "vehicleIndex": 3},
                "targetOut": True,
            },
        ),
        (
            PinNotHonoured(pin=Pin(driver=5), target_out=False),
            {
                "kind": "PIN_NOT_HONOURED",
                "pin": {"kind": "TO_DRIVER", "driverIndex": 5},
                "targetOut": False,
            },
        ),
        (
            PinNotHonoured(pin=Pin(target_sent=False), target_out=True),
            {"kind": "PIN_NOT_HONOURED", "pin": {"kind": "TARGET_NOT_SENT"}, "targetOut": True},
        ),
        (
            Capacity(
                weight_kg=11.5,
                volume_l=12.5,
                largest_weight_capacity_kg=13.5,
                largest_volume_capacity_l=14.5,
            ),
            {
                "kind": "CAPACITY",
                "weightKilograms": 11.5,
                "volumeLitres": 12.5,
                "largestWeightCapacityKilograms": 13.5,
                "largestVolumeCapacityLitres": 14.5,
            },
        ),
        (
            TimeWindow(window_end=30_000.0, earliest_arrival=31_000.0),
            {"kind": "TIME_WINDOW", "windowEnd": 30_000, "earliestArrival": 31_000},
        ),
        (
            Shift(latest_return=57_600.0, earliest_return=58_000.0),
            {"kind": "SHIFT", "latestReturn": 57_600, "earliestReturn": 58_000},
        ),
        (
            DepotHours(depot_closes=72_000.0, earliest_return=73_000.0),
            {"kind": "DEPOT_HOURS", "depotCloses": 72_000, "earliestReturn": 73_000},
        ),
        (Displaced(), {"kind": "DISPLACED"}),
    ],
)
def test_given_each_drop_reason_when_answered_then_the_client_apis_kind_and_its_facts(
    solved: Solved, reason: DropReason, expected: dict[str, object]
) -> None:
    outcome = dataclasses.replace(solved, drop_reasons={4: reason})

    assert to_answer_json(outcome)["drops"] == [{"orderIndex": 4, "reason": expected}]


@pytest.mark.parametrize("value", [float("nan"), float("inf")])
def test_given_a_cost_that_is_no_number_when_answered_then_refused(
    solved: Solved, value: float
) -> None:
    # JSON has neither, so it would go out as null where the contract requires a number.
    cost = dataclasses.replace(solved.cost, travel=value)

    with pytest.raises(NotFiniteError, match="travel"):
        to_contract_outcome(dataclasses.replace(solved, cost=cost))


def test_given_seven_different_costs_when_answered_then_each_under_its_own_name(
    solved: Solved,
) -> None:
    cost = Cost(
        travel=1.0,
        drops=2.0,
        door_window=4.0,
        fixed_vehicles=8.0,
        lateness=16.0,
        orphaned_stops=32.0,
        moved_stops=64.0,
    )

    assert to_answer_json(dataclasses.replace(solved, cost=cost))["cost"] == {
        "travel": 1.0,
        "drops": 2.0,
        "doorWindow": 4.0,
        "fixedVehicles": 8.0,
        "lateness": 16.0,
        "orphanedStops": 32.0,
        "movedStops": 64.0,
        "total": 127.0,
    }


@pytest.mark.parametrize(
    ("budget", "sent"),
    [
        pytest.param(TimeLimit(30.0), {"kind": "TIME_LIMIT", "seconds": 30}, id="time"),
        pytest.param(IterationLimit(500), {"kind": "ITERATION_LIMIT", "iterations": 500}, id="it"),
        pytest.param(SolutionLimit(9), {"kind": "SOLUTION_LIMIT", "solutions": 9}, id="solution"),
    ],
)
def test_given_each_budget_kind_when_answered_then_the_stats_name_it_and_what_was_reached(
    solved: Solved, budget: Budget, sent: dict[str, object]
) -> None:
    stats = SolveStats(
        solver="ortools",
        version="9.15",
        seed=42,
        budget=budget,
        search_seconds=12.5,
        reached=SolutionLimit(37),
    )

    assert to_answer_json(dataclasses.replace(solved, stats=stats))["stats"] == {
        "solver": "ortools",
        "version": "9.15",
        "seed": 42,
        "budget": sent,
        "searchSeconds": 12.5,
        "reached": {"kind": "SOLUTION_LIMIT", "solutions": 37},
    }


def test_given_a_solution_that_breaks_two_rules_when_answered_then_both_with_their_facts(
    solved: Solved,
) -> None:
    report = dataclasses.replace(
        solved.report,
        violations=(
            Violation(RuleId.BR_03, route=1, order=2, vehicle=3, driver=4, seconds=90.0),
            Violation(RuleId.BR_05, route=1, vehicle=5, kilograms=6.5, litres=7.5),
        ),
    )

    assert to_answer_json(Rejected(report=report, stats=solved.stats))["violations"] == [
        {"rule": "BR-03", "orderIndex": 2, "vehicleIndex": 3, "driverIndex": 4, "seconds": 90},
        {"rule": "BR-05", "vehicleIndex": 5, "kilograms": 6.5, "litres": 7.5},
    ]
