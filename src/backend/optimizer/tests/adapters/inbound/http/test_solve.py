"""`POST /v1/solve`, mostly through the app, under solution limits only (`CLAUDE.md`).

A test that needs a chosen outcome, such as a rejection or an idle route, names a fake solver,
which the file's one worker holds beside OR-Tools. What no request can reach is tested on the
response mapping itself.
"""

import dataclasses
from collections.abc import Iterator
from typing import Any

import pytest
from fastapi.testclient import TestClient

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.adapters.inbound.http.responses import (
    NotWholeError,
    to_contract_outcome,
    to_core_cause,
)
from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import SolverRegistry
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.exclusions import VehicleExclusion
from tests.adapters.inbound.http.clients import loaded_client
from tests.adapters.inbound.http.solve_bodies import (
    DISTANCES,
    DURATIONS,
    NO_ROAD,
    SEED,
    daily_body,
    order,
    vehicle,
)
from tests.adapters.inbound.worker.targets import (
    DROPPING,
    FINDING_NOTHING,
    IDLING,
    NOTHING_FOUND,
    OVERLOADING,
    TRACED,
)
from tests.application.fakes import FAKE, VERSION, FakeSolver, serving

ONE_SOLUTION = {"kind": "SOLUTION_LIMIT", "solutions": 1}
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
HEAVY = 600.0
"""More than the default vehicle's 500 kilograms."""


@pytest.fixture(scope="module")
def client() -> Iterator[TestClient]:
    with loaded_client() as loaded:
        yield loaded


def post(client: TestClient, body: dict[str, Any]) -> Any:
    response = client.post("/v1/solve", json=body)
    assert response.status_code == 200, response.text
    return response.json()


def drops_of(answer: Any) -> list[Any]:
    assert answer["kind"] == "SOLVED", answer
    return list(answer["drops"])


def test_given_a_small_day_when_posted_then_200_solved_with_routes_timings_and_stats(
    client: TestClient,
) -> None:
    answer = post(client, daily_body())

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


def test_given_a_vehicle_on_the_second_driver_when_posted_then_the_route_names_each_by_its_own_index(  # noqa: E501 -- the case in full
    client: TestClient,
) -> None:
    (route,) = post(client, daily_body(vehicles=[vehicle(driverIndex=1)], drivers=2))["routes"]

    assert (route["vehicleIndex"], route["driverIndex"]) == (0, 1)


def test_given_a_traced_request_when_solved_then_the_worker_runs_under_its_trace_id(
    client: TestClient,
) -> None:
    # ADR-164: whatever the worker logs during the solve carries this ID.
    headers = {"traceparent": f"00-{TRACE_ID}-00f067aa0ba902b7-01"}

    response = client.post("/v1/solve", json=daily_body(solver=TRACED), headers=headers)

    assert response.json()["message"] == TRACE_ID


def test_given_an_order_with_no_location_when_posted_then_dropped_as_missing_location(
    client: TestClient,
) -> None:
    answer = post(client, daily_body(orders=[order(), order(locationIndex=None)]))

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "MISSING_LOCATION"}}]


def test_given_minus_one_between_the_depot_and_an_order_when_posted_then_dropped_as_unreachable_location(  # noqa: E501 -- the issue's Given/When/Then name
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    durations = [row[:] for row in DURATIONS]
    distances = [row[:] for row in DISTANCES]
    for there in (durations, distances):
        there[0][2] = there[2][0] = NO_ROAD

    answer = post(
        client,
        daily_body(
            orders=[order(), order(locationIndex=2)], durations=durations, distances=distances
        ),
    )

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "UNREACHABLE_LOCATION"}}]


def test_given_an_order_outside_the_service_area_when_posted_then_dropped_as_unreachable_location(
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    answer = post(
        client, daily_body(orders=[order(), order(locationIndex=2, outsideServiceArea=True)])
    )

    assert drops_of(answer) == [{"orderIndex": 1, "reason": {"kind": "UNREACHABLE_LOCATION"}}]


def test_given_an_order_pinned_to_a_target_not_sent_when_posted_then_dropped_as_pin_not_honoured_with_the_target_out(  # noqa: E501 -- the issue's Given/When/Then name
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    answer = post(client, daily_body(orders=[order(), order(pin={"kind": "TARGET_NOT_SENT"})]))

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


def test_given_an_order_heavier_than_every_vehicle_when_posted_then_dropped_for_capacity_with_its_fact(  # noqa: E501 -- the issue's Given/When/Then name
    client: TestClient,
) -> (  # noqa: E501 -- the issue's Given/When/Then name
    None
):
    answer = post(
        client, daily_body(orders=[order(), order(weightKilograms=HEAVY)], solver=DROPPING)
    )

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


def test_given_a_fake_infeasible_solver_when_posted_then_200_rejected_with_every_violation(
    client: TestClient,
) -> None:
    # NFR-170: the validator, not the solver, judges every solution before it leaves.
    answer = post(
        client, daily_body(orders=[order(), order(weightKilograms=HEAVY)], solver=OVERLOADING)
    )

    # No route index goes out: it is the solution's own, which the core can't read.
    assert answer["kind"] == "REJECTED"
    assert answer["violations"] == [{"rule": "BR-05", "vehicleIndex": 0, "kilograms": 102.5}]
    assert answer["stats"]["solver"] == OVERLOADING


def test_given_a_solver_that_finds_nothing_when_posted_then_200_failed_without_reached(
    client: TestClient,
) -> None:
    answer = post(client, daily_body(solver=FINDING_NOTHING))

    assert answer == {
        "kind": "FAILED",
        "failureReason": "NO_SOLUTION_WITHIN_BUDGET",
        "message": NOTHING_FOUND,
        "stats": {
            "solver": FINDING_NOTHING,
            "version": VERSION,
            "seed": SEED,
            "budget": ONE_SOLUTION,
            "searchSeconds": answer["stats"]["searchSeconds"],
        },
    }


def test_given_an_idle_vehicle_when_posted_then_its_route_has_no_stops_and_null_times(
    client: TestClient,
) -> None:
    answer = post(
        client,
        daily_body(vehicles=[vehicle(), vehicle(driverIndex=1)], drivers=2, solver=IDLING),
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


def test_given_an_excluded_vehicle_when_posted_then_its_cause_has_the_cores_name(
    client: TestClient,
) -> None:
    answer = post(
        client,
        daily_body(
            depots=[{"locationIndex": 0}, {"locationIndex": None}],
            vehicles=[vehicle(), vehicle(startDepotIndex=1, endDepotIndex=1, driverIndex=1)],
            drivers=2,
        ),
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
    # A daily solve gives only the first two, so the rest are named here rather than posted: they
    # come from a re-optimization's vehicle state (ADR-050).
    assert to_core_cause(exclusion) == cause


def test_given_a_time_that_is_not_whole_when_answered_then_refused_not_rounded() -> None:
    # The contract allows no such input, so the request is built past it: a research-style
    # service of half a second, which a product solve never has.
    request = to_daily_request(api.DailyRequest.model_validate(daily_body(solver=FAKE)))
    (whole,) = request.inputs.orders
    half_second = dataclasses.replace(whole, service_s=120.5)
    request = dataclasses.replace(
        request, inputs=dataclasses.replace(request.inputs, orders=(half_second,))
    )
    outcome = Solve(SolverRegistry([FakeSolver(serving(0))]), MonotonicStopwatch()).run(request)

    with pytest.raises(NotWholeError, match="departure"):
        to_contract_outcome(outcome)
