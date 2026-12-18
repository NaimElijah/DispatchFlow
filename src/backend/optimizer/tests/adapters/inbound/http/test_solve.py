"""`POST /v1/solve` through the app, under solution limits only (`CLAUDE.md`).

On this branch the OR-Tools solver drops nothing it can route (#176 brings drops), so a test that
needs a dropped or a refused order gives the app the fake solver of `tests/application/fakes.py`.
"""

import dataclasses
from collections.abc import Sequence
from typing import Any

import pytest
from fastapi.testclient import TestClient

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import daily_request
from dispatchflow_optimizer.adapters.inbound.http.responses import (
    NotWholeError,
    exclusion_cause,
    solve_outcome,
)
from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import (
    SearchFailedError,
    SearchFailure,
    Solver,
    SolverRegistry,
)
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.exclusions import VehicleExclusion
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution
from tests.adapters.inbound.http.solve_bodies import (
    DISTANCES,
    DURATIONS,
    NO_ROAD,
    SEED,
    daily_body,
    order,
    vehicle,
)
from tests.application.fakes import FAKE, VERSION, FakeSolver, raising, serving

ONE_SOLUTION = {"kind": "SOLUTION_LIMIT", "solutions": 1}
HEAVY = 600.0
"""More than the default vehicle's 500 kilograms."""


def post(body: dict[str, Any], solvers: Sequence[Solver] | None = None) -> Any:
    with TestClient(create_app(solvers)) as client:
        response = client.post("/v1/solve", json=body)
    assert response.status_code == 200, response.text
    return response.json()


def drops_of(answer: Any) -> list[Any]:
    assert answer["kind"] == "SOLVED", answer
    return list(answer["drops"])


def test_given_a_small_day_when_posted_then_200_solved_with_routes_timings_and_stats() -> None:
    answer = post(daily_body())

    # The route leaves at shift start plus the allowance (FR-67), reaches the order 660 buffered
    # seconds later, waits for its window, serves it for two minutes, and drives 770 back.
    assert answer == {
        "kind": "SOLVED",
        "routes": [
            {
                "vehicleIndex": 0,
                "driverIndex": 0,
                "stops": [
                    {
                        "orderIndex": 0,
                        "arrival": 26_760,
                        "start": 28_800,
                        "departure": 28_920,
                        "legIn": {"seconds": 660, "metres": 6_000},
                    }
                ],
                "leavesAt": 26_100,
                "returnsAt": 29_690,
                "legToEnd": {"seconds": 770, "metres": 7_000},
            }
        ],
        "drops": [],
        "excludedVehicles": [],
        # Travel is per bucket without the buffer (FR-402): 600 out and 700 back.
        "cost": {
            "travel": 1_300.0,
            "drops": 0.0,
            "doorWindow": 0.0,
            "fixedVehicles": 1_800.0,
            "lateness": 0.0,
            "orphanedStops": 0.0,
            "movedStops": 0.0,
            "total": 3_100.0,
        },
        "stats": {
            "solver": "ortools",
            "version": OrToolsSolver().version,
            "seed": SEED,
            "budget": ONE_SOLUTION,
            "searchSeconds": answer["stats"]["searchSeconds"],
            "reached": ONE_SOLUTION,
        },
    }
    assert answer["stats"]["searchSeconds"] >= 0


def test_given_an_order_with_no_location_when_posted_then_dropped_as_missing_location() -> None:
    answer = post(daily_body(orders=[order(), order(locationIndex=None)]))

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "MISSING_LOCATION"}}]


def test_given_minus_one_between_the_depot_and_an_order_when_posted_then_dropped_as_unreachable_location() -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    durations = [row[:] for row in DURATIONS]
    distances = [row[:] for row in DISTANCES]
    for there in (durations, distances):
        there[0][2] = there[2][0] = NO_ROAD

    answer = post(
        daily_body(
            orders=[order(), order(locationIndex=2)], durations=durations, distances=distances
        )
    )

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "UNREACHABLE_LOCATION"}}]


def test_given_an_order_outside_the_service_area_when_posted_then_dropped_as_unreachable_location() -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    answer = post(daily_body(orders=[order(), order(locationIndex=2, outsideServiceArea=True)]))

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "UNREACHABLE_LOCATION"}}]


def test_given_an_order_pinned_to_a_target_not_sent_when_posted_then_dropped_as_pin_not_honoured_with_the_target_out() -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    answer = post(daily_body(orders=[order(), order(pin={"kind": "TARGET_NOT_SENT"})]))

    assert drops_of(answer) == [
        {
            "orderIndex": 1,
            "reason": {
                "kind": "PIN_NOT_HONOURED",
                "pin": {"kind": "TARGET_NOT_SENT"},
                "targetOut": True,
            },
        }
    ]


def test_given_an_order_heavier_than_every_vehicle_when_posted_then_dropped_for_capacity_with_its_fact() -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    fake = FakeSolver(serving(0, dropped=frozenset({1})))

    answer = post(daily_body(orders=[order(), order(weightKilograms=HEAVY)], solver=FAKE), [fake])

    assert drops_of(answer) == [
        {
            "orderIndex": 1,
            "reason": {
                "kind": "CAPACITY",
                "weightKilograms": HEAVY,
                "volumeLitres": 4.0,
                "largestWeightCapacityKilograms": 500.0,
                "largestVolumeCapacityLitres": 2_000.0,
            },
        }
    ]


def test_given_a_fake_infeasible_solver_when_posted_then_200_rejected_with_every_violation() -> (
    None
):
    # NFR-170: the validator, not the solver, judges every solution before it leaves.
    fake = FakeSolver(serving(0, 1))

    answer = post(daily_body(orders=[order(), order(weightKilograms=HEAVY)], solver=FAKE), [fake])

    # The route's index is the solution's own, which the core can't read (#156's review, item 15).
    assert answer["kind"] == "REJECTED"
    assert answer["violations"] == [{"rule": "BR-05", "vehicleIndex": 0, "kilograms": 102.5}]
    assert answer["stats"]["solver"] == FAKE


def test_given_a_solver_that_finds_nothing_when_posted_then_200_failed_without_reached() -> None:
    message = f"{FAKE} found no solution within its budget."
    fake = FakeSolver(raising(SearchFailedError(SearchFailure.NO_SOLUTION_WITHIN_BUDGET, message)))

    answer = post(daily_body(solver=FAKE), [fake])

    assert answer == {
        "kind": "FAILED",
        "failureReason": "NO_SOLUTION_WITHIN_BUDGET",
        "message": message,
        "stats": {
            "solver": FAKE,
            "version": VERSION,
            "seed": SEED,
            "budget": ONE_SOLUTION,
            "searchSeconds": answer["stats"]["searchSeconds"],
        },
    }


def test_given_an_idle_vehicle_when_posted_then_its_route_has_no_stops_and_null_times() -> None:
    def one_idle(problem: Problem) -> Solution:
        busy, idle = (
            Route(vehicle=vehicle, driver=vehicle, start=0, end=0, stops=stops)
            for vehicle, stops in ((0, (0,)), (1, ()))
        )
        return Solution(routes=(busy, idle), dropped=frozenset())

    answer = post(
        daily_body(vehicles=[vehicle(), vehicle(driverIndex=1)], drivers=2, solver=FAKE),
        [FakeSolver(one_idle)],
    )

    # ADR-112 point 6: a route with no stops is sent, and not driven.
    assert answer["routes"][1] == {
        "vehicleIndex": 1,
        "driverIndex": 1,
        "stops": [],
        "leavesAt": None,
        "returnsAt": None,
        "legToEnd": None,
    }


def test_given_an_excluded_vehicle_when_posted_then_its_cause_has_the_cores_name() -> None:
    answer = post(
        daily_body(
            depots=[{"locationIndex": 0}, {"locationIndex": None}],
            vehicles=[vehicle(), vehicle(startDepotIndex=1, endDepotIndex=1, driverIndex=1)],
            drivers=2,
        )
    )

    assert answer["excludedVehicles"] == [{"vehicleIndex": 1, "cause": "DEPOT_WITHOUT_LOCATION"}]


@pytest.mark.parametrize(
    ("exclusion", "cause"),
    [
        (VehicleExclusion.DEPOT_WITHOUT_LOCATION, "DEPOT_WITHOUT_LOCATION"),
        (VehicleExclusion.NO_ROAD_BETWEEN_DEPOTS, "NO_ROAD_BETWEEN_DEPOTS"),
        (VehicleExclusion.UNAVAILABLE, "VEHICLE_UNAVAILABLE"),
        (VehicleExclusion.NO_DRIVER, "NO_DRIVER"),
        (VehicleExclusion.OUT_OF_SHIFT, "SHIFT_RAN_OUT"),
        (VehicleExclusion.FINISHED, "ROUTE_FINISHED"),
        (VehicleExclusion.WITHDRAWN, "WITHDRAWN"),
    ],
)
def test_given_each_vehicle_exclusion_when_named_then_the_cores_cause(
    exclusion: VehicleExclusion, cause: str
) -> None:
    # A daily solve gives only the first two, so the rest are named here rather than posted; a
    # re-optimization's answer uses the same names (#156's review, item 7).
    assert exclusion_cause(exclusion) == cause


def test_given_a_time_that_is_not_whole_when_answered_then_refused_not_rounded() -> None:
    # The contract allows no such input, so the request is built past it: a research-style
    # service of half a second, which a product solve never has.
    request = daily_request(api.DailyRequest.model_validate(daily_body(solver=FAKE)))
    (whole,) = request.inputs.orders
    half_second = dataclasses.replace(whole, service_s=120.5)
    request = dataclasses.replace(
        request, inputs=dataclasses.replace(request.inputs, orders=(half_second,))
    )
    outcome = Solve(SolverRegistry([FakeSolver(serving(0))]), MonotonicStopwatch()).run(request)

    with pytest.raises(NotWholeError, match="departure"):
        solve_outcome(outcome)
