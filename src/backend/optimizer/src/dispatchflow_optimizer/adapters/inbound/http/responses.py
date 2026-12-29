"""Turns a solve's outcome into the solve contract's answer, in the shapes #156's review decided.

Every time goes out as whole seconds of the date (item 6). A product solve's times are whole by
construction: every time the core sends is, and every buffered leg is rounded up (ADR-048), so a
time that isn't is a defect, refused here rather than rounded. A route with no stops goes out with
its times null (item 13), so no NaN or infinity reaches the body.

The answer is built under the contract's own keys and validated once against the generated model.
The models declare those keys as aliases inside `Annotated`, which mypy can't read, so building
them field by field would type-check against names the contract doesn't use. A key the outcome
leaves out stays unset, and the route answers without it: the contract's optional fields are not
nullable.
"""

import math
from collections.abc import Mapping
from typing import Any, Final, assert_never

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.application.outcomes import (
    Failed,
    Rejected,
    Solved,
    SolveOutcome,
    SolveStats,
)
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SolutionLimit,
    TimeLimit,
)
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
from dispatchflow_optimizer.domain.exclusions import VehicleExclusion
from dispatchflow_optimizer.domain.feasibility import RouteTiming, Violation
from dispatchflow_optimizer.domain.objective import Cost
from dispatchflow_optimizer.domain.problem import Pin
from dispatchflow_optimizer.domain.solution import Route

type Json = dict[str, Any]

CORE_CAUSES: Final[Mapping[VehicleExclusion, str]] = {
    VehicleExclusion.DEPOT_WITHOUT_LOCATION: "DEPOT_WITHOUT_LOCATION",
    VehicleExclusion.NO_ROAD_BETWEEN_DEPOTS: "NO_ROAD_BETWEEN_DEPOTS",
    VehicleExclusion.UNAVAILABLE: "VEHICLE_UNAVAILABLE",
    VehicleExclusion.NO_DRIVER: "NO_DRIVER",
    VehicleExclusion.OUT_OF_SHIFT: "SHIFT_RAN_OUT",
    VehicleExclusion.FINISHED: "ROUTE_FINISHED",
    VehicleExclusion.WITHDRAWN: "WITHDRAWN",
}
"""Each vehicle exclusion under the name the core gives its cause (#156's review, item 7)."""


class NotWholeError(ValueError):
    """A time or a distance the answer must send as a whole number is not one: a defect here."""


class NotFiniteError(ValueError):
    """A number the answer must send is NaN or infinite, which JSON can't hold: a defect here."""


def solve_outcome(outcome: SolveOutcome) -> api.SolveOutcome:
    """Maps a solve's outcome to the contract's answer.

    Args:
        outcome: The use case's answer.

    Returns:
        The solved, rejected or failed answer, with its stats.

    Raises:
        NotWholeError: If a time or a distance the contract sends as an integer is not finite and
            whole; a product solve never gives one.
        NotFiniteError: If any other number is NaN or infinite.
        pydantic.ValidationError: If the answer breaks the contract, which is a defect here.
    """
    match outcome:
        case Solved():
            answer = _solved(outcome)
        case Rejected(report=report, stats=stats):
            # The route's index is the solution's own, which the core can't read (item 15).
            answer = {
                "kind": "REJECTED",
                "violations": [_violation(violation) for violation in report.violations],
                "stats": _stats(stats),
            }
        case Failed(kind=kind, error=error, stats=stats):
            answer = {
                "kind": "FAILED",
                "failureReason": kind.value,
                "message": error,
                "stats": _stats(stats),
            }
        case _:
            assert_never(outcome)
    return api.SolveOutcome.model_validate(answer)


def exclusion_cause(exclusion: VehicleExclusion) -> str:
    """Names a vehicle's exclusion as the core names its cause (#156's review, item 7).

    Args:
        exclusion: Why the vehicle drives no route.

    Returns:
        The contract's cause, such as `VEHICLE_UNAVAILABLE` for `UNAVAILABLE`.
    """
    return CORE_CAUSES[exclusion]


def _solved(outcome: Solved) -> Json:
    timings = outcome.report.timings
    return {
        "kind": "SOLVED",
        "routes": [
            _route(route, timing)
            for route, timing in zip(outcome.solution.routes, timings, strict=True)
        ],
        "drops": [
            {"orderIndex": order, "reason": _drop_reason(outcome.drop_reasons[order])}
            for order in sorted(outcome.drop_reasons)
        ],
        "excludedVehicles": [
            {"vehicleIndex": vehicle, "cause": exclusion_cause(outcome.excluded[vehicle])}
            for vehicle in sorted(outcome.excluded)
        ],
        "cost": _cost(outcome.cost),
        "stats": _stats(outcome.stats),
    }


def _route(route: Route, timing: RouteTiming) -> Json:
    answer: Json = {"vehicleIndex": route.vehicle, "driverIndex": route.driver}
    if not route.stops:
        # ADR-112 point 6: a route with no stops is not driven, so it has no times.
        return answer | {"stops": [], "leavesAt": None, "returnsAt": None, "legToEnd": None}
    return answer | {
        "stops": [
            {
                "orderIndex": order,
                "arrival": _whole("arrival", timing.arrival[position]),
                "start": _whole("start", timing.start[position]),
                "departure": _whole("departure", timing.departure[position]),
                "legIn": _leg(timing, position),
            }
            for position, order in enumerate(route.stops)
        ],
        "leavesAt": _whole("leavesAt", timing.leaves_at),
        "returnsAt": _whole("returnsAt", timing.returns_at),
        "legToEnd": _leg(timing, len(route.stops)),
    }


def _leg(timing: RouteTiming, position: int) -> Json:
    return {
        "seconds": _whole("leg seconds", timing.leg_seconds[position]),
        "metres": _whole("leg metres", timing.leg_metres[position]),
    }


def _drop_reason(reason: DropReason) -> Json:
    # The client API's kind names (#156's review, item 5).
    match reason:
        case MissingLocation():
            return {"kind": "MISSING_LOCATION"}
        case NoVehicleAvailable():
            return {"kind": "NO_VEHICLE_AVAILABLE"}
        case UnreachableLocation():
            return {"kind": "UNREACHABLE_LOCATION"}
        case RemovedByDispatcher():
            return {"kind": "REMOVED_BY_DISPATCHER"}
        case PinNotHonoured(pin=pin, target_out=target_out):
            return {"kind": "PIN_NOT_HONOURED", "pin": _dropped_pin(pin), "targetOut": target_out}
        case Capacity():
            return {
                "kind": "CAPACITY",
                "weightKilograms": _finite("weightKilograms", reason.weight_kg),
                "volumeLitres": _finite("volumeLitres", reason.volume_l),
                "largestWeightCapacityKilograms": _finite(
                    "largestWeightCapacityKilograms", reason.largest_weight_capacity_kg
                ),
                "largestVolumeCapacityLitres": _finite(
                    "largestVolumeCapacityLitres", reason.largest_volume_capacity_l
                ),
            }
        case TimeWindow(window_end=window_end, earliest_arrival=earliest_arrival):
            return {
                "kind": "TIME_WINDOW",
                "windowEnd": _whole("windowEnd", window_end),
                "earliestArrival": _whole("earliestArrival", earliest_arrival),
            }
        case Shift(latest_return=latest_return, earliest_return=earliest_return):
            return {
                "kind": "SHIFT",
                "latestReturn": _whole("latestReturn", latest_return),
                "earliestReturn": _whole("earliestReturn", earliest_return),
            }
        case DepotHours(depot_closes=depot_closes, earliest_return=earliest_return):
            return {
                "kind": "DEPOT_HOURS",
                "depotCloses": _whole("depotCloses", depot_closes),
                "earliestReturn": _whole("earliestReturn", earliest_return),
            }
        case Displaced():
            return {"kind": "DISPLACED"}
        case _:
            assert_never(reason)


def _dropped_pin(pin: Pin) -> Json:
    if not pin.target_sent:
        return {"kind": "TARGET_NOT_SENT"}
    if pin.vehicle is not None:
        return {"kind": "TO_VEHICLE", "vehicleIndex": pin.vehicle}
    return {"kind": "TO_DRIVER", "driverIndex": pin.driver}


def _violation(violation: Violation) -> Json:
    concerns = {
        "orderIndex": violation.order,
        "vehicleIndex": violation.vehicle,
        "driverIndex": violation.driver,
        "kilograms": violation.kilograms,
        "litres": violation.litres,
    }
    answer: Json = {"rule": violation.rule.value}
    answer |= {key: _finite(key, value) for key, value in concerns.items() if value is not None}
    if violation.seconds is not None:
        answer["seconds"] = _whole("violation seconds", violation.seconds)
    return answer


def _cost(cost: Cost) -> Json:
    return {
        "travel": _finite("travel", cost.travel),
        "drops": _finite("drops", cost.drops),
        "doorWindow": _finite("doorWindow", cost.door_window),
        "fixedVehicles": _finite("fixedVehicles", cost.fixed_vehicles),
        "lateness": _finite("lateness", cost.lateness),
        "orphanedStops": _finite("orphanedStops", cost.orphaned_stops),
        "movedStops": _finite("movedStops", cost.moved_stops),
        "total": _finite("total", cost.total),
    }


def _stats(stats: SolveStats) -> Json:
    answer: Json = {
        "solver": stats.solver,
        "version": stats.version,
        "seed": stats.seed,
        "budget": _budget(stats.budget),
        "searchSeconds": _finite("searchSeconds", stats.search_seconds),
    }
    # A failed search reached nothing, so the answer leaves `reached` out.
    if stats.reached is not None:
        answer["reached"] = _budget(stats.reached)
    return answer


def _budget(budget: Budget) -> Json:
    match budget:
        case TimeLimit(seconds=seconds):
            return {"kind": "TIME_LIMIT", "seconds": _whole("time limit", seconds)}
        case IterationLimit(iterations=iterations):
            return {"kind": "ITERATION_LIMIT", "iterations": iterations}
        case SolutionLimit(solutions=solutions):
            return {"kind": "SOLUTION_LIMIT", "solutions": solutions}
        case _:
            assert_never(budget)


def _finite(name: str, value: float) -> float:
    if not math.isfinite(value):
        raise NotFiniteError(f"{name} must be finite to answer: {value}")
    return value


def _whole(name: str, value: float) -> int:
    number = float(value)
    if not math.isfinite(number) or not number.is_integer():
        raise NotWholeError(f"{name} must be whole and finite to answer: {number}")
    return int(number)
