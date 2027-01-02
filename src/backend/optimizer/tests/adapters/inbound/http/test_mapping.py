"""`to_daily_request` turns a solve's request body into the domain's request, or refuses it."""

import math
from typing import Any

import numpy as np
import pytest

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SolutionLimit,
    TimeLimit,
)
from dispatchflow_optimizer.domain.errors import InvalidProblemError
from dispatchflow_optimizer.domain.factory import DepotSpec, DriverSpec, OrderSpec, VehicleSpec
from dispatchflow_optimizer.domain.problem import Pin
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel
from tests.adapters.inbound.http.solve_bodies import NO_ROAD, encode_matrix

DURATIONS = [[0, 600], [700, 0]]
DISTANCES = [[0, 5_000], [6_000, 0]]


def order(**overrides: object) -> dict[str, object]:
    return {
        "locationIndex": 1,
        "weightKilograms": 2.5,
        "volumeLitres": 4.0,
        "serviceSeconds": 120,
        "windowStart": 32_400,
        "windowEnd": 36_000,
        "priority": 2,
        "leaveAtDoor": True,
        "outsideServiceArea": False,
        **overrides,
    }


def body(
    *,
    orders: list[dict[str, object]] | None = None,
    depot: dict[str, object] | None = None,
    durations: str | None = None,
    distances: str | None = None,
    budget: dict[str, object] | None = None,
) -> api.DailyRequest:
    raw: dict[str, Any] = {
        "solver": "ortools",
        "seed": 7,
        "budget": budget or {"kind": "SOLUTION_LIMIT", "solutions": 10},
        "inputs": {
            "matrix": {
                "locationCount": 2,
                "durations": durations or encode_matrix(DURATIONS),
                "distances": distances or encode_matrix(DISTANCES),
            },
            "orders": [order()] if orders is None else orders,
            "depots": [
                depot or {"locationIndex": 0, "hours": {"opens": 21_600, "closes": 72_000}},
                {"locationIndex": 1},
            ],
            "vehicles": [
                {
                    "startDepotIndex": 0,
                    "endDepotIndex": 1,
                    "weightCapacityKilograms": 500.0,
                    "volumeCapacityLitres": 2_000.0,
                    "driverIndex": 2,
                }
            ],
            "drivers": [{"shiftStart": 25_200, "shiftEnd": 57_600}],
            "orderIndexesRemovedByDispatcher": [0],
            "travel": {
                "buckets": [{"start": 25_200, "end": 32_400, "factor": 1.4}],
                "offPeakFactor": 1.2,
                "bufferFraction": 0.1,
            },
            "dayLengthSeconds": 90_000,
            "fixedVehicleCostSeconds": 1_800,
            "doorWindowRate": 2.0,
            "breaksReserved": True,
            "departureAllowanceSeconds": 900,
        },
    }
    return api.DailyRequest.model_validate(raw)


def test_given_a_small_day_when_mapped_then_every_field_reaches_the_daily_request() -> None:
    request = to_daily_request(body())

    inputs = request.inputs
    assert (request.solver, request.seed, request.budget) == ("ortools", 7, SolutionLimit(10))
    assert inputs.orders == (
        OrderSpec(
            location=1,
            weight_kg=2.5,
            volume_l=4.0,
            service_s=120.0,
            window_start=32_400.0,
            window_end=36_000.0,
            priority=2,
            leave_at_door=True,
        ),
    )
    assert inputs.depots == (
        DepotSpec(location=0, opens=21_600.0, closes=72_000.0),
        DepotSpec(location=1),
    )
    assert inputs.vehicles == (
        VehicleSpec(
            start_depot=0,
            end_depot=1,
            weight_capacity_kg=500.0,
            volume_capacity_l=2_000.0,
            driver=2,
        ),
    )
    assert inputs.drivers == (DriverSpec(shift_start=25_200.0, shift_end=57_600.0),)
    np.testing.assert_array_equal(inputs.durations, DURATIONS)
    np.testing.assert_array_equal(inputs.distances, DISTANCES)
    # bufferFraction and the domain's buffer are both fractions: 0.1 is 10% (FR-227).
    assert inputs.travel == TravelTimeModel(
        buckets=(TravelBucket(start=25_200.0, end=32_400.0, factor=1.4),),
        off_peak_factor=1.2,
        buffer=0.1,
    )
    assert (
        inputs.day_length,
        inputs.fixed_vehicle_cost,
        inputs.door_window_rate,
        inputs.breaks_reserved,
        inputs.departure_allowance,
        inputs.removed_by_dispatcher,
    ) == (90_000.0, 1_800.0, 2.0, True, 900.0, frozenset({0}))


def test_given_minus_one_in_a_matrix_when_mapped_then_no_road_is_nan() -> None:
    durations = [[0, NO_ROAD], [700, 0]]
    distances = [[0, NO_ROAD], [6_000, 0]]

    inputs = to_daily_request(
        body(durations=encode_matrix(durations), distances=encode_matrix(distances))
    ).inputs

    # ADR-052: the contract's -1 is the domain's NaN, which every rule reads as no road.
    for decoded in (np.asarray(inputs.durations), np.asarray(inputs.distances)):
        assert decoded.dtype == np.float64
        assert math.isnan(decoded[0, 1])
        assert not np.isnan(decoded[1, 0])


@pytest.mark.parametrize("name", ["durations", "distances"])
@pytest.mark.parametrize(
    "rows", [[[0, 600, 1]], [[0, 600], [700, 0], [1, 2]]], ids=["short", "long"]
)
def test_given_a_matrix_of_the_wrong_length_when_mapped_then_invalid_problem_naming_no_value(
    name: str, rows: list[list[int]]
) -> None:
    with pytest.raises(InvalidProblemError, match=f"matrix.{name}") as raised:
        if name == "durations":
            to_daily_request(body(durations=encode_matrix(rows)))
        else:
            to_daily_request(body(distances=encode_matrix(rows)))

    # NFR-19: the matrices describe customers' places, so the message quotes none of them.
    assert "600" not in str(raised.value)


@pytest.mark.parametrize("encoded", ["not base64!", "AAAAéAAA"], ids=["ascii", "not ascii"])
def test_given_a_matrix_that_is_not_base64_when_mapped_then_invalid_problem(encoded: str) -> None:
    with pytest.raises(InvalidProblemError, match="matrix.durations"):
        to_daily_request(body(durations=encoded))


@pytest.mark.parametrize("name", ["serviceSeconds", "windowStart", "windowEnd"])
def test_given_a_number_no_float_holds_when_mapped_then_invalid_problem_naming_no_value(
    name: str,
) -> None:
    with pytest.raises(InvalidProblemError) as raised:
        to_daily_request(body(orders=[order(**{name: 10**400})]))

    assert "000" not in str(raised.value)


@pytest.mark.parametrize(
    ("pin", "expected"),
    [
        pytest.param({"kind": "TO_VEHICLE", "vehicleIndex": 0}, Pin(vehicle=0), id="vehicle"),
        pytest.param({"kind": "TO_DRIVER", "driverIndex": 0}, Pin(driver=0), id="driver"),
        pytest.param({"kind": "TARGET_NOT_SENT"}, Pin(target_sent=False), id="target not sent"),
    ],
)
def test_given_each_pin_kind_when_mapped_then_the_domains_pin(
    pin: dict[str, object], expected: Pin
) -> None:
    (mapped,) = to_daily_request(body(orders=[order(pin=pin)])).inputs.orders

    assert mapped.pin == expected


def test_given_an_order_removed_twice_when_mapped_then_invalid_problem() -> None:
    twice = body()
    twice.inputs.order_indexes_removed_by_dispatcher *= 2

    # The contract's uniqueItems, which the generated model doesn't check.
    with pytest.raises(InvalidProblemError, match="orderIndexesRemovedByDispatcher"):
        to_daily_request(twice)


def test_given_an_order_outside_the_service_area_when_mapped_then_flagged() -> None:
    (mapped,) = to_daily_request(body(orders=[order(outsideServiceArea=True)])).inputs.orders

    assert mapped.outside_service_area


def test_given_an_order_with_no_location_when_mapped_then_none() -> None:
    (mapped,) = to_daily_request(body(orders=[order(locationIndex=None)])).inputs.orders

    assert mapped.location is None


def test_given_a_depot_with_no_hours_when_mapped_then_no_opening_or_closing() -> None:
    depot, _ = to_daily_request(body(depot={"locationIndex": 0})).inputs.depots

    assert depot == DepotSpec(location=0, opens=None, closes=None)


@pytest.mark.parametrize(
    ("budget", "expected"),
    [
        pytest.param({"kind": "TIME_LIMIT", "seconds": 30}, TimeLimit(30.0), id="time"),
        pytest.param({"kind": "ITERATION_LIMIT", "iterations": 500}, IterationLimit(500), id="it"),
        pytest.param({"kind": "SOLUTION_LIMIT", "solutions": 3}, SolutionLimit(3), id="solution"),
    ],
)
def test_given_each_budget_kind_when_mapped_then_the_ports_budget(
    budget: dict[str, object], expected: Budget
) -> None:
    assert to_daily_request(body(budget=budget)).budget == expected
