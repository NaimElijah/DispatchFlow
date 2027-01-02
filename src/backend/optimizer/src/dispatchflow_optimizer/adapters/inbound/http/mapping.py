"""Turns the solve contract's request into the application's `DailyRequest`.

Of the service's own modules, only the HTTP adapter reads the generated models (`CLAUDE.md`), so
the use cases never see a transport type (TS §2.1, rule 4). The mapping decodes and renames. It
refuses what the factory can't see: a matrix that is not base64 or has the wrong number of bytes, a
number larger than a float holds, and an order listed twice as removed by the dispatcher. The
domain values it builds refuse what they can't hold: a bucket that doesn't end after it starts,
buckets that overlap, and a pin's index past int64. `ProblemFactory` refuses what else no problem
can hold. Every index passes straight through, as the contract already sends positions, and every
time is seconds of the date (ADR-088).
"""

import base64
from typing import Final, assert_never

import numpy as np
import numpy.typing as npt
from pydantic import MISSING

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SolutionLimit,
    TimeLimit,
)
from dispatchflow_optimizer.application.requests import DailyInputs, DailyRequest
from dispatchflow_optimizer.domain.errors import InvalidProblemError
from dispatchflow_optimizer.domain.factory import DepotSpec, DriverSpec, OrderSpec, VehicleSpec
from dispatchflow_optimizer.domain.problem import Pin
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel

MATRIX_ENTRY: Final = np.dtype("<i4")
"""A matrix entry as the contract sends it: a little-endian int32, the rows one after another
(ADR-052)."""

NO_ROAD: Final = -1
"""The contract's matrix entry for a pair with no road (ADR-052); the domain holds NaN."""


def to_daily_request(body: api.DailyRequest) -> DailyRequest:
    """Maps a daily solve's request to the use case's.

    Args:
        body: The request, already validated against the contract.

    Returns:
        The same day, solver, budget and seed in the application's types.

    Raises:
        InvalidProblemError: If a matrix is not base64, or holds a number of bytes other than
            4 × the location count squared. The message names the matrix, with its byte count when
            that is wrong, and never an entry: the matrices describe customers' places (NFR-19).
            Also if a number is larger than a float holds, which the contract's int64 format
            doesn't refuse here, if an order is listed twice as removed by the dispatcher, if a
            bucket doesn't end after it starts or overlaps another, or if a pin's index lies
            outside int64.
    """
    try:
        inputs = _to_daily_inputs(body.inputs)
    except OverflowError as error:
        raise InvalidProblemError("a number is too large for a float") from error
    return DailyRequest(
        inputs=inputs,
        solver=body.solver,
        budget=_to_budget(body.budget),
        seed=body.seed,
    )


def _to_daily_inputs(inputs: api.DailyInputs) -> DailyInputs:
    size = inputs.matrix.location_count
    return DailyInputs(
        orders=tuple(_to_order_spec(order) for order in inputs.orders),
        depots=tuple(_to_depot_spec(depot) for depot in inputs.depots),
        vehicles=tuple(_to_vehicle_spec(vehicle) for vehicle in inputs.vehicles),
        drivers=tuple(
            DriverSpec(
                shift_start=float(driver.shift_start.root), shift_end=float(driver.shift_end.root)
            )
            for driver in inputs.drivers
        ),
        durations=_parse_matrix("durations", inputs.matrix.durations, size),
        distances=_parse_matrix("distances", inputs.matrix.distances, size),
        travel=_to_travel_time_model(inputs.travel),
        day_length=float(inputs.day_length_seconds),
        fixed_vehicle_cost=float(inputs.fixed_vehicle_cost_seconds),
        door_window_rate=inputs.door_window_rate,
        breaks_reserved=inputs.breaks_reserved,
        departure_allowance=float(inputs.departure_allowance_seconds),
        removed_by_dispatcher=_to_removed_orders(inputs),
    )


def _to_removed_orders(inputs: api.DailyInputs) -> frozenset[int]:
    listed = [item.root for item in inputs.order_indexes_removed_by_dispatcher]
    removed = frozenset(listed)
    # The contract's uniqueItems, which the generator leaves out of the model.
    if len(removed) != len(listed):
        raise InvalidProblemError("orderIndexesRemovedByDispatcher names an order twice")
    return removed


def _parse_matrix(name: str, encoded: str, size: int) -> npt.NDArray[np.float64]:
    try:
        raw = base64.b64decode(encoded, validate=True)
    except ValueError as error:
        # Not binascii.Error alone: a character outside ASCII raises its parent, ValueError.
        raise InvalidProblemError(f"matrix.{name} is not base64") from error
    expected = size * size * MATRIX_ENTRY.itemsize
    if len(raw) != expected:
        # Not the count the sender gave: an int of more than 4,300 digits refuses to be printed.
        raise InvalidProblemError(
            f"matrix.{name} holds {len(raw)} bytes, not 4 for each pair of its locations"
        )
    entries = np.frombuffer(raw, dtype=MATRIX_ENTRY).reshape(size, size).astype(np.float64)
    entries[entries == NO_ROAD] = np.nan
    return entries


def _to_order_spec(order: api.OrderSpec) -> OrderSpec:
    return OrderSpec(
        location=order.location_index,
        weight_kg=order.weight_kilograms,
        volume_l=order.volume_litres,
        service_s=float(order.service_seconds),
        window_start=float(order.window_start.root),
        window_end=float(order.window_end.root),
        priority=order.priority,
        leave_at_door=order.leave_at_door,
        pin=None if order.pin is MISSING else _to_pin(order.pin),
        outside_service_area=order.outside_service_area,
    )


def _to_pin(pin: api.Pin) -> Pin:
    match pin.root:
        case api.PinToVehicle(vehicle_index=vehicle):
            return Pin(vehicle=vehicle)
        case api.PinToDriver(driver_index=driver):
            return Pin(driver=driver)
        case api.PinTargetNotSent():
            return Pin(target_sent=False)
        case _:
            assert_never(pin.root)


def _to_depot_spec(depot: api.DepotSpec) -> DepotSpec:
    if depot.hours is MISSING:
        return DepotSpec(location=depot.location_index)
    return DepotSpec(
        location=depot.location_index,
        opens=float(depot.hours.opens.root),
        closes=float(depot.hours.closes.root),
    )


def _to_vehicle_spec(vehicle: api.VehicleSpec) -> VehicleSpec:
    return VehicleSpec(
        start_depot=vehicle.start_depot_index,
        end_depot=vehicle.end_depot_index,
        weight_capacity_kg=vehicle.weight_capacity_kilograms,
        volume_capacity_l=vehicle.volume_capacity_litres,
        driver=vehicle.driver_index,
    )


def _to_travel_time_model(travel: api.TravelTimeModel) -> TravelTimeModel:
    # bufferFraction and the domain's buffer are both fractions, 0.1 for 10% (FR-227).
    return TravelTimeModel(
        buckets=tuple(
            TravelBucket(
                start=float(bucket.start.root), end=float(bucket.end.root), factor=bucket.factor
            )
            for bucket in travel.buckets
        ),
        off_peak_factor=travel.off_peak_factor,
        buffer=travel.buffer_fraction,
    )


def _to_budget(budget: api.Budget) -> Budget:
    match budget.root:
        case api.TimeLimit(seconds=seconds):
            return TimeLimit(float(seconds))
        case api.IterationLimit(iterations=iterations):
            return IterationLimit(iterations)
        case api.SolutionLimit(solutions=solutions):
            return SolutionLimit(solutions)
        case _:
            assert_never(budget.root)
