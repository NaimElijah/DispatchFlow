"""The crafted-violation catalogue (NFR-169) and the limit cases (NFR-168, NFR-194).

Each case breaks a rule one way and names the exact set of rules the validator must report,
which holds a second rule where one cannot break without the other. Most daily cases start from one
feasible day: a depot at point 0, a vehicle carrying 10 kg and 10 l with a driver on shift 0 to
1,000, and two orders at points 100 and 200 with 10 s of service. Served in order, the route arrives
at 100 and 210 and returns at 420.

The re-optimization cases start from one live day instead: at 150, the vehicle has delivered the
order at 100 and has the order at 200 left, so it is placed at the first order at 150, arrives at
the second at 250 and returns at 460.

The travel-model cases use one-order days: a vehicle leaves the depot at its shift start for one
order 1,000 s away, on the Alpha's travel model, its peaks at 1.3 (FR-321) and a 10% buffer
(FR-227). Each breaks its rule only on that model, and two tests pin a peak's end, which a bucket
excludes (FR-408).

Further tests cover how the validator times a route, what else it accepts, and that it refuses an
index past the problem.
"""

import math
from collections.abc import Callable
from dataclasses import replace
from functools import partial

import pytest

from dispatchflow_optimizer.domain.factory import VehicleState
from dispatchflow_optimizer.domain.problem import Pin, Problem
from dispatchflow_optimizer.domain.rules import RuleId
from dispatchflow_optimizer.domain.solution import InvalidSolutionError, Route, Solution
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel
from tests.domain.builders import DAY, DEPOT_LOCATION, DayBuilder, LiveDay, delivered

SHIFT = (0.0, 1_000.0)
RETURN = 420.0
WITHIN_TOLERANCE = 5e-7
PAST_TOLERANCE = 2e-6


def a_day(
    *,
    first: dict[str, object] | None = None,
    second: dict[str, object] | None = None,
    shift: tuple[float, float] = SHIFT,
    weight: float = 10,
    volume: float = 10,
) -> DayBuilder:
    day = DayBuilder()
    day.add_vehicle(weight=weight, volume=volume, shift=shift)
    day.add_order(100, service=10, **(first or {}))  # type: ignore[arg-type]
    day.add_order(200, service=10, **(second or {}))  # type: ignore[arg-type]
    return day


def route_of(
    vehicle: int,
    driver: int,
    *stops: int,
    start: int = DEPOT_LOCATION,
    end: int = DEPOT_LOCATION,
    planned: tuple[float, ...] | None = None,
) -> Route:
    return Route(
        vehicle=vehicle, driver=driver, start=start, end=end, stops=stops, planned_starts=planned
    )


def served_in_order(*stops: int, planned: tuple[float, ...] | None = None) -> Solution:
    return Solution(routes=(route_of(0, 0, *stops, planned=planned),), dropped=frozenset())


def solution_of(*routes: Route, dropped: frozenset[int] = frozenset()) -> Solution:
    return Solution(routes=routes, dropped=dropped)


Case = Callable[[], tuple[Problem, Solution]]


def feasible() -> tuple[Problem, Solution]:
    return a_day().build(), served_in_order(0, 1)


def window_missed() -> tuple[Problem, Solution]:
    return a_day(second={"window": (0, 150)}).build(), served_in_order(0, 1)


def claimed_start_before_window_opens() -> tuple[Problem, Solution]:
    # A claim before a hard window opens breaks the window, not the service time.
    return a_day(first={"window": (50, 1_000)}).build(), served_in_order(0, 1, planned=(40, 210))


def claimed_start_ignores_service() -> tuple[Problem, Solution]:
    # The claim reaches order 1 at 200, as if order 0 took no service time.
    return a_day().build(), served_in_order(0, 1, planned=(100, 200))


def claimed_start_ignores_the_departure_allowance() -> tuple[Problem, Solution]:
    # The route leaves 30 s after the shift starts, so order 0 starts at 130, not 100.
    day = a_day()
    day.departure_allowance = 30
    return day.build(), served_in_order(0, 1, planned=(100, 240))


def claimed_start_ignores_travel() -> tuple[Problem, Solution]:
    # The claim serves order 0 at 0, as if the depot were at its door.
    return a_day().build(), served_in_order(0, 1, planned=(0, 210))


def overweight() -> tuple[Problem, Solution]:
    return a_day(first={"weight": 6}, second={"weight": 5}).build(), served_in_order(0, 1)


def over_volume() -> tuple[Problem, Solution]:
    return a_day(first={"volume": 6}, second={"volume": 5}).build(), served_in_order(0, 1)


def back_after_shift() -> tuple[Problem, Solution]:
    return a_day(shift=(0, RETURN - 1)).build(), served_in_order(0, 1)


def served_twice() -> tuple[Problem, Solution]:
    return a_day().build(), served_in_order(0, 1, 0)


def served_and_dropped() -> tuple[Problem, Solution]:
    solution = served_in_order(0, 1)
    return a_day().build(), replace(solution, dropped=frozenset({0}))


def neither_served_nor_dropped() -> tuple[Problem, Solution]:
    return a_day().build(), served_in_order(1)


def no_location_served() -> tuple[Problem, Solution]:
    day = a_day()
    hidden = day.add_order(None)
    return day.build(), served_in_order(0, hidden, 1)


def unreachable_served() -> tuple[Problem, Solution]:
    day = a_day()
    island = day.add_order(150, reachable=False)
    return day.build(), served_in_order(0, island, 1)


def outside_the_service_area_served() -> tuple[Problem, Solution]:
    # ADR-139 decision 6: the road reaches it, so only its exclusion makes serving it wrong.
    day = a_day()
    outside = day.add_order(150, outside=True)
    return day.build(), served_in_order(0, outside, 1)


def no_road_from_this_vehicles_depot() -> tuple[Problem, Solution]:
    # The order is routable through vehicle 0; vehicle 1's depot has no road to it.
    day = a_day()
    island = day.add_depot(5_000, reachable=False)
    day.add_vehicle(start_depot=island, end_depot=island)
    where = day.depots[island].location or 0
    other = route_of(1, 1, 1, start=where, end=where)
    return day.build(), solution_of(route_of(0, 0, 0), other)


def no_road_back_to_the_end_depot() -> tuple[Problem, Solution]:
    # Order 1 is routable through the second depot, but has no road back to depot 0.
    day = a_day()
    other = day.add_depot(500)
    day.add_vehicle(start_depot=other, end_depot=other)
    day.remove_road(day.location_of(1), DEPOT_LOCATION)
    return day.build(), served_in_order(0, 1)


def driver_not_rostered_to_the_vehicle() -> tuple[Problem, Solution]:
    day = a_day()
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)
    return day.build(), solution_of(route_of(0, 1, 0, 1))


def vehicle_drives_twice() -> tuple[Problem, Solution]:
    return a_day().build(), solution_of(route_of(0, 0, 0), route_of(0, 0, 1))


def driver_drives_twice() -> tuple[Problem, Solution]:
    # Two routes share driver 0, so the second drives vehicle 1 without its rostered driver.
    day = a_day()
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)
    return day.build(), solution_of(route_of(0, 0, 0), route_of(1, 0, 1))


def starts_away_from_depot() -> tuple[Problem, Solution]:
    day = a_day()
    other = day.add_depot(0)
    start = day.depots[other].location or 0
    return day.build(), solution_of(route_of(0, 0, 0, 1, start=start))


def ends_away_from_depot() -> tuple[Problem, Solution]:
    day = a_day()
    other = day.add_depot(0)
    end = day.depots[other].location or 0
    return day.build(), solution_of(route_of(0, 0, 0, 1, end=end))


def vehicle_without_depot_location() -> tuple[Problem, Solution]:
    day = a_day()
    nowhere = day.add_depot(None)
    day.add_vehicle(weight=10, volume=10, shift=SHIFT, start_depot=nowhere, end_depot=nowhere)
    return day.build(), solution_of(route_of(1, 1, 0, 1))


def vehicle_without_road_between_depots() -> tuple[Problem, Solution]:
    day = a_day()
    island = day.add_depot(5_000, reachable=False)
    day.add_vehicle(start_depot=0, end_depot=island)
    end = day.depots[island].location or 0
    return day.build(), solution_of(route_of(1, 1, end=end), dropped=frozenset({0, 1}))


def back_after_depot_closes() -> tuple[Problem, Solution]:
    day = a_day()
    day.set_depot_hours(closes=RETURN - 1)
    return day.build(), served_in_order(0, 1)


def break_reserve_missed() -> tuple[Problem, Solution]:
    # A 6-hour shift: the route must return by 21,600 - 2,700 = 18,900, and returns at 18,902.
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(weight=10, volume=10, shift=(0, 21_600))
    day.add_order(9_451)
    return day.build(), served_in_order(0)


def back_after_shift_with_breaks() -> tuple[Problem, Solution]:
    # Past the shift end, so past the break reserve too.
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(weight=10, volume=10, shift=(0, 21_600))
    day.add_order(10_801)
    return day.build(), served_in_order(0)


def door_stop_after_shift() -> tuple[Problem, Solution]:
    # The door stop is reached at 100, after the shift ends at 99; so is the return.
    day = DayBuilder()
    day.add_vehicle(shift=(0, 99))
    day.add_order(100, door=True, window=(0, 50))
    return day.build(), served_in_order(0)


def door_stop_after_date() -> tuple[Problem, Solution]:
    # The shift ends with the date at 150 (FR-190), so the door stop misses both.
    day = DayBuilder(day_length=150)
    day.add_vehicle(shift=(0, 150))
    day.add_order(200, door=True, window=(0, 50))
    return day.build(), served_in_order(0)


def pinned_to_another_vehicle() -> tuple[Problem, Solution]:
    day = a_day(first={"pin": Pin(vehicle=1)})
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)
    return day.build(), served_in_order(0, 1)


def pinned_to_another_driver() -> tuple[Problem, Solution]:
    day = a_day(first={"pin": Pin(driver=1)})
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)
    return day.build(), served_in_order(0, 1)


def pinned_to_a_target_not_sent() -> tuple[Problem, Solution]:
    # FR-228: no vehicle in the request honours it, so serving it breaks the pin, not BR-14.
    return a_day(first={"pin": Pin(target_sent=False)}).build(), served_in_order(0, 1)


# --- re-optimization (ADR-050, ADR-105) ---

NOW = 150.0


def a_live_day(*, second_vehicle: VehicleState | None = None) -> LiveDay:
    # Vehicle 0 delivered order 0 at 100 and has order 1 left. A second vehicle, when asked for,
    # has driver 1, and order 2 at 300 is new to the date.
    day = DayBuilder()
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)
    day.add_order(100, service=10)
    day.add_order(200, service=10)
    live = LiveDay(day, now=NOW)
    live.set_route(0, delivered(0, 100), 1)
    if second_vehicle is not None:
        day.add_vehicle(weight=10, volume=10, shift=SHIFT)
        day.add_order(300, service=10)
        live.states[1] = second_vehicle
    return live


def live_day_with_withdrawn_vehicle() -> tuple[LiveDay, int]:
    # Vehicle 1 delivered order 2 and still had order 3 when it was marked unavailable, so it is
    # withdrawn, ends where it served order 2, and order 3 is an orphan.
    live = a_live_day(second_vehicle=VehicleState.UNAVAILABLE)
    live.day.add_order(400, service=10)
    live.set_route(1, delivered(2, 120), 3)
    return live, live.day.location_of(2)


def remaining_route(live: LiveDay, *stops: int) -> Route:
    return route_of(0, 0, *stops, start=live.day.location_of(0))


def reoptimized_feasibly() -> tuple[Problem, Solution]:
    live = a_live_day()
    return live.build(), solution_of(remaining_route(live, 1))


def locked_stop_served_again() -> tuple[Problem, Solution]:
    live = a_live_day()
    return live.build(), solution_of(remaining_route(live, 0, 1))


def heavy_locked_stop_served_again() -> tuple[Problem, Solution]:
    # Its 50 kg left the vehicle with its delivery, so only BR-10 is broken, never BR-05.
    live = a_live_day()
    live.day.orders[0] = replace(live.day.orders[0], weight_kg=50)
    return live.build(), solution_of(remaining_route(live, 0, 1))


def late_stop_returning_past_the_shift() -> tuple[Problem, Solution]:
    # BR-107 keeps order 1 50 s past its window end, within its shift; the return at 460 is not.
    live = a_live_day()
    live.day.orders[1] = replace(live.day.orders[1], window_end=200)
    live.day.drivers[0] = replace(live.day.drivers[0], shift_end=400)
    return live.build(), solution_of(remaining_route(live, 1))


def locked_stop_dropped() -> tuple[Problem, Solution]:
    live = a_live_day()
    return live.build(), solution_of(remaining_route(live, 1), dropped=frozenset({0}))


def starts_at_the_depot_not_where_the_vehicle_is() -> tuple[Problem, Solution]:
    return a_live_day().build(), solution_of(route_of(0, 0, 1))


def withdrawn_route_ends_at_its_depot() -> tuple[Problem, Solution]:
    live, last = live_day_with_withdrawn_vehicle()
    withdrawn = route_of(1, 1, start=last, end=DEPOT_LOCATION)
    return live.build(), solution_of(remaining_route(live, 1), withdrawn, dropped=frozenset({3}))


def stop_moved_off_its_vehicle() -> tuple[Problem, Solution]:
    live = a_live_day(second_vehicle=VehicleState.ACTIVE)
    return live.build(), solution_of(
        remaining_route(live), route_of(1, 1, 1, 2), dropped=frozenset()
    )


def stop_on_an_unavailable_vehicle() -> tuple[Problem, Solution]:
    live = a_live_day(second_vehicle=VehicleState.UNAVAILABLE)
    return live.build(), solution_of(remaining_route(live, 1), route_of(1, 1, 2))


def stop_on_a_vehicle_without_a_driver() -> tuple[Problem, Solution]:
    # Driver 1 is on the date, but the vehicle has none, so the route breaks BR-20 as well.
    live = a_live_day(second_vehicle=VehicleState.NO_DRIVER)
    live.without_driver.add(1)
    return live.build(), solution_of(remaining_route(live, 1), route_of(1, 1, 2))


def stop_added_to_a_finished_route() -> tuple[Problem, Solution]:
    live = a_live_day(second_vehicle=VehicleState.FINISHED)
    return live.build(), solution_of(remaining_route(live, 1), route_of(1, 1, 2))


def stop_added_to_a_withdrawn_route() -> tuple[Problem, Solution]:
    live, last = live_day_with_withdrawn_vehicle()
    withdrawn = route_of(1, 1, 3, start=last, end=last)
    return live.build(), solution_of(remaining_route(live, 1), withdrawn)


# The Alpha's travel model (ADR-048): 07:00-09:30 and 15:30-18:30 at 1.3 (FR-321), off-peak at 1,
# and a 10% buffer (FR-227). Each case below is accepted on the static model, factor 1 and no
# buffer, and breaks its rule only on this one, which
# test_given_a_travel_model_case_on_the_static_model_when_validated_then_accepted checks. Each leg
# is base x factor x 1.1, rounded up past CEILING_SLACK (ADR-098). Off-peak, 1,000 s is exactly
# 1,100. At the peak's 1.3, float64 gives 1,430.0000000000002, and the slack keeps it at 1,430
# rather than 1,431. A route leaves the depot at its shift start.
MORNING_PEAK = TravelBucket(25_200, 34_200, 1.3)
EVENING_PEAK = TravelBucket(55_800, 66_600, 1.3)
PRODUCT_TRAVEL = TravelTimeModel(
    buckets=(MORNING_PEAK, EVENING_PEAK), off_peak_factor=1.0, buffer=0.1
)
# The same buffer with no peaks, to show which cases break only because of a peak.
BUFFER_ONLY = TravelTimeModel(buckets=(), off_peak_factor=1.0, buffer=0.1)
TEN_AM = 36_000.0
EIGHT_AM = 28_800.0
# A shift long enough that its end never binds.
LONG_SHIFT = 20_000.0
# The order's point on the line, so its leg from the depot is 1,000 base seconds each way.
ORDER_POINT = 1_000.0


def one_order_day(
    travel: TravelTimeModel,
    *,
    shift: tuple[float, float],
    window: tuple[float, float] = (0.0, DAY),
    service: float = 0.0,
    breaks_reserved: bool = False,
) -> DayBuilder:
    day = DayBuilder(travel=travel, breaks_reserved=breaks_reserved)
    day.add_vehicle(weight=10, volume=10, shift=shift)
    day.add_order(ORDER_POINT, window=window, service=service)
    return day


def window_missed_by_the_buffer(travel: TravelTimeModel) -> tuple[Problem, Solution]:
    # Leaves at 10:00, off-peak: buffered, 36,000 + 1,100 = 37,100, past the window's 37,050;
    # static, 37,000.
    day = one_order_day(travel, shift=(TEN_AM, TEN_AM + LONG_SHIFT), window=(0, 37_050))
    return day.build(), served_in_order(0)


def window_missed_in_the_peak(travel: TravelTimeModel) -> tuple[Problem, Solution]:
    # Leaves at 08:00, in the morning peak: 28,800 + 1,430 = 30,230, past the window's 30,000.
    # The buffer alone would arrive at 29,900 and the static model at 29,800, both in time.
    day = one_order_day(travel, shift=(EIGHT_AM, EIGHT_AM + LONG_SHIFT), window=(0, 30_000))
    return day.build(), served_in_order(0)


def back_after_shift_on_the_buffered_return(travel: TravelTimeModel) -> tuple[Problem, Solution]:
    # Out 36,000 + 1,100 = 37,100, back 37,100 + 1,100 = 38,200, past the shift's 38,100;
    # static, back at 38,000.
    day = one_order_day(travel, shift=(TEN_AM, 38_100))
    return day.build(), served_in_order(0)


def break_reserve_missed_on_the_buffered_return(
    travel: TravelTimeModel,
) -> tuple[Problem, Solution]:
    # A 6-hour shift, 36,000 to 57,600, must be back by 57,600 - 2,700 = 54,900. With 16,800 s of
    # service: 37,100 + 16,800 = 53,900, departing off-peak, back at 55,000, past the reserve but
    # inside the shift; static, back at 37,000 + 16,800 + 1,000 = 54,800.
    day = one_order_day(
        travel, shift=(TEN_AM, TEN_AM + 21_600), service=16_800, breaks_reserved=True
    )
    return day.build(), served_in_order(0)


def back_after_depot_closes_on_the_buffered_return(
    travel: TravelTimeModel,
) -> tuple[Problem, Solution]:
    # Out 36,000 + 1,100 = 37,100, back 37,100 + 1,100 = 38,200, past the depot's closing at
    # 38,100; static, back at 38,000.
    day = one_order_day(travel, shift=(TEN_AM, TEN_AM + LONG_SHIFT))
    day.set_depot_hours(closes=38_100)
    return day.build(), served_in_order(0)


def claimed_start_on_unbuffered_times(travel: TravelTimeModel) -> tuple[Problem, Solution]:
    # The claim, 37,000, leaves out the buffer; the validator starts service at 37,100.
    day = one_order_day(travel, shift=(TEN_AM, TEN_AM + LONG_SHIFT))
    return day.build(), served_in_order(0, planned=(37_000,))


def claimed_start_at_the_off_peak_factor(travel: TravelTimeModel) -> tuple[Problem, Solution]:
    # The claim, 28,800 + 1,100 = 29,900, buffers the leg but takes the off-peak factor for an
    # 08:00 departure; the validator starts service at 30,230.
    day = one_order_day(travel, shift=(EIGHT_AM, EIGHT_AM + LONG_SHIFT))
    return day.build(), served_in_order(0, planned=(29_900,))


def back_after_shift_after_service_in_the_evening_peak(
    travel: TravelTimeModel,
) -> tuple[Problem, Solution]:
    # Leaves at 50,000, off-peak, in at 51,100. Service ends at 56,100, inside the 15:30 peak, so
    # the return takes 1,430: back at 57,530, past the shift's 57,500. A return timed at the
    # arrival's off-peak factor would be back at 57,200 (FR-400); static, back at 57,000.
    day = one_order_day(travel, shift=(50_000, 57_500), service=5_000)
    return day.build(), served_in_order(0)


TravelCase = Callable[[TravelTimeModel], tuple[Problem, Solution]]
TRAVEL_MODEL_CASES: dict[str, tuple[TravelCase, frozenset[RuleId]]] = {
    "BR-03 window missed by the buffer": (window_missed_by_the_buffer, frozenset({RuleId.BR_03})),
    "BR-03 window missed in the peak": (window_missed_in_the_peak, frozenset({RuleId.BR_03})),
    "BR-06 back after shift on the buffered return": (
        back_after_shift_on_the_buffered_return,
        frozenset({RuleId.BR_06}),
    ),
    "BR-06 back after shift after service in the evening peak": (
        back_after_shift_after_service_in_the_evening_peak,
        frozenset({RuleId.BR_06}),
    ),
    "BR-105 break reserve missed on the buffered return": (
        break_reserve_missed_on_the_buffered_return,
        frozenset({RuleId.BR_105}),
    ),
    "BR-46 back after depot closes on the buffered return": (
        back_after_depot_closes_on_the_buffered_return,
        frozenset({RuleId.BR_46}),
    ),
    "BR-04 claimed start on unbuffered times": (
        claimed_start_on_unbuffered_times,
        frozenset({RuleId.BR_04}),
    ),
    "BR-04 claimed start at the off-peak factor": (
        claimed_start_at_the_off_peak_factor,
        frozenset({RuleId.BR_04}),
    ),
}
# The two cases that break only because of the morning peak.
PEAK_ONLY_CASES = ("BR-03 window missed in the peak", "BR-04 claimed start at the off-peak factor")


R = RuleId
CATALOGUE: dict[str, tuple[Case, frozenset[RuleId]]] = {
    **{
        name: (partial(case, PRODUCT_TRAVEL), rules)
        for name, (case, rules) in TRAVEL_MODEL_CASES.items()
    },
    "BR-03 window missed": (window_missed, frozenset({R.BR_03})),
    "BR-03 claimed start before the window": (
        claimed_start_before_window_opens,
        frozenset({R.BR_03}),
    ),
    "BR-04 claimed start ignores service": (claimed_start_ignores_service, frozenset({R.BR_04})),
    "BR-04 claimed start ignores travel": (claimed_start_ignores_travel, frozenset({R.BR_04})),
    "BR-04 claimed start ignores the departure allowance": (
        claimed_start_ignores_the_departure_allowance,
        frozenset({R.BR_04}),
    ),
    "BR-05 by weight": (overweight, frozenset({R.BR_05})),
    "BR-05 by volume": (over_volume, frozenset({R.BR_05})),
    "BR-06 back after shift": (back_after_shift, frozenset({R.BR_06})),
    "BR-06 and BR-105 back after shift": (
        back_after_shift_with_breaks,
        frozenset({R.BR_06, R.BR_105}),
    ),
    "BR-07 served twice": (served_twice, frozenset({R.BR_07})),
    "BR-07 served and dropped": (served_and_dropped, frozenset({R.BR_07})),
    "BR-07 neither served nor dropped": (neither_served_nor_dropped, frozenset({R.BR_07})),
    "BR-14 no location served": (no_location_served, frozenset({R.BR_14})),
    "BR-14 unreachable served": (unreachable_served, frozenset({R.BR_14})),
    "BR-14 outside the service area served": (
        outside_the_service_area_served,
        frozenset({R.BR_14}),
    ),
    "BR-14 no road from the depot": (no_road_from_this_vehicles_depot, frozenset({R.BR_14})),
    "BR-14 no road back to the depot": (no_road_back_to_the_end_depot, frozenset({R.BR_14})),
    "BR-20 driver not rostered": (driver_not_rostered_to_the_vehicle, frozenset({R.BR_20})),
    "BR-39 by vehicle": (vehicle_drives_twice, frozenset({R.BR_39})),
    "BR-39 by driver": (driver_drives_twice, frozenset({R.BR_20, R.BR_39})),
    "BR-40 by start": (starts_away_from_depot, frozenset({R.BR_40})),
    "BR-40 by end": (ends_away_from_depot, frozenset({R.BR_40})),
    "BR-40 depot without location": (vehicle_without_depot_location, frozenset({R.BR_40})),
    "BR-40 no road between depots": (vehicle_without_road_between_depots, frozenset({R.BR_40})),
    "BR-46 back after depot closes": (back_after_depot_closes, frozenset({R.BR_46})),
    "BR-105 break reserve missed": (break_reserve_missed, frozenset({R.BR_105})),
    "BR-119 door stop after shift": (door_stop_after_shift, frozenset({R.BR_119, R.BR_06})),
    "BR-119 door stop after date": (door_stop_after_date, frozenset({R.BR_119, R.BR_06})),
    "FR-91 pinned to another vehicle": (pinned_to_another_vehicle, frozenset({R.FR_91})),
    "FR-91 pinned to another driver": (pinned_to_another_driver, frozenset({R.FR_91})),
    "FR-91 pinned to a target not sent": (pinned_to_a_target_not_sent, frozenset({R.FR_91})),
    "BR-10 locked stop served again": (locked_stop_served_again, frozenset({R.BR_10})),
    "BR-10 locked stop dropped": (locked_stop_dropped, frozenset({R.BR_10})),
    "BR-10 heavy locked stop served again": (
        heavy_locked_stop_served_again,
        frozenset({R.BR_10}),
    ),
    "BR-107 late stop returning past the shift": (
        late_stop_returning_past_the_shift,
        frozenset({R.BR_06}),
    ),
    "BR-51 starts at the depot, not where the vehicle is": (
        starts_at_the_depot_not_where_the_vehicle_is,
        frozenset({R.BR_51}),
    ),
    "BR-52 withdrawn route ends at its depot": (
        withdrawn_route_ends_at_its_depot,
        frozenset({R.BR_52}),
    ),
    "BR-106 stop moved off its vehicle": (stop_moved_off_its_vehicle, frozenset({R.BR_106})),
    "BR-106 stop on an unavailable vehicle": (
        stop_on_an_unavailable_vehicle,
        frozenset({R.BR_106}),
    ),
    "BR-106 and BR-20 stop on a vehicle without a driver": (
        stop_on_a_vehicle_without_a_driver,
        frozenset({R.BR_106, R.BR_20}),
    ),
    "BR-108 stop added to a finished route": (
        stop_added_to_a_finished_route,
        frozenset({R.BR_108}),
    ),
    "BR-108 stop added to a withdrawn route": (
        stop_added_to_a_withdrawn_route,
        frozenset({R.BR_108}),
    ),
}


def test_given_the_baseline_day_when_validated_then_accepted() -> None:
    problem, solution = feasible()

    report = problem.validate(solution)

    assert report.violations == ()
    assert report.is_accepted


def test_given_the_live_baseline_day_when_validated_then_accepted() -> None:
    problem, solution = reoptimized_feasibly()

    report = problem.validate(solution)

    assert report.violations == ()
    assert report.timings[0].leaves_at == NOW
    assert report.timings[0].returns_at == 460


@pytest.mark.parametrize("name", sorted(CATALOGUE))
def test_given_a_crafted_violation_when_validated_then_exactly_its_rules_reported(
    name: str,
) -> None:
    case, expected = CATALOGUE[name]
    problem, solution = case()

    report = problem.validate(solution)

    assert report.broken_rules() == expected
    assert not report.is_accepted


def test_given_the_catalogue_when_listed_then_every_daily_rule_has_a_case() -> None:
    covered = frozenset().union(*(expected for _, expected in CATALOGUE.values()))

    assert covered == frozenset(RuleId)


@pytest.mark.parametrize("name", sorted(TRAVEL_MODEL_CASES))
def test_given_a_travel_model_case_on_the_static_model_when_validated_then_accepted(
    name: str,
) -> None:
    case, _ = TRAVEL_MODEL_CASES[name]
    problem, solution = case(TravelTimeModel.static())

    report = problem.validate(solution)

    assert report.violations == ()


@pytest.mark.parametrize("name", PEAK_ONLY_CASES)
def test_given_a_peak_case_with_the_buffer_and_no_peak_when_validated_then_accepted(
    name: str,
) -> None:
    # Off-peak the buffered leg arrives at 29,900, inside the 30,000 window, and the claimed
    # 29,900 equals the validator's start: only the peak's 1.3 breaks either rule.
    case, _ = TRAVEL_MODEL_CASES[name]
    problem, solution = case(BUFFER_ONLY)

    report = problem.validate(solution)

    assert report.violations == ()


def a_leg_departing_at(departure: float) -> tuple[Problem, Solution]:
    # The window closes at 09:30 + 1,100, when a leg leaving at 09:30, off-peak, arrives.
    day = one_order_day(
        PRODUCT_TRAVEL,
        shift=(departure, departure + LONG_SHIFT),
        window=(0, MORNING_PEAK.end + 1_100),
    )
    return day.build(), served_in_order(0)


def test_given_a_leg_departing_at_the_peaks_end_when_validated_then_off_peak_and_accepted() -> None:
    # A bucket excludes its end (FR-408): 09:30 is off-peak, 1,000 x 1.1 = 1,100, in at 35,300.
    problem, solution = a_leg_departing_at(MORNING_PEAK.end)

    report = problem.validate(solution)

    assert report.violations == ()
    assert report.timings[0].arrival[0] == MORNING_PEAK.end + 1_100


def test_given_a_leg_departing_a_second_before_the_peaks_end_when_validated_then_br03() -> None:
    # 09:29:59 is in the peak: 1,000 x 1.3 x 1.1 = 1,430, in at 35,629, past the window's 35,300.
    problem, solution = a_leg_departing_at(MORNING_PEAK.end - 1)

    report = problem.validate(solution)

    assert report.broken_rules() == frozenset({RuleId.BR_03})
    assert report.timings[0].arrival[0] == MORNING_PEAK.end - 1 + 1_430


def test_given_two_broken_rules_when_validated_then_both_reported() -> None:
    problem = a_day(first={"weight": 6}, second={"weight": 5, "window": (0, 150)}).build()

    report = problem.validate(served_in_order(0, 1))

    assert report.broken_rules() == {RuleId.BR_03, RuleId.BR_05}


def test_given_a_missed_window_when_validated_then_order_route_and_seconds_named() -> None:
    problem, solution = window_missed()

    (violation,) = problem.validate(solution).violations

    assert (violation.route, violation.order, violation.vehicle) == (0, 1, 0)
    assert violation.seconds == pytest.approx(60)


def test_given_too_much_weight_and_volume_when_validated_then_each_excess_reported() -> None:
    problem = a_day(first={"weight": 6, "volume": 8}, second={"weight": 5, "volume": 4}).build()

    violations = problem.validate(served_in_order(0, 1)).violations

    assert {(v.kilograms, v.litres) for v in violations} == {(1.0, None), (None, 2.0)}


def test_given_a_driver_not_rostered_when_validated_then_timed_on_the_rostered_shift() -> None:
    # Driver 1's shift would end before the return; the rostered driver 0's does not.
    day = a_day()
    day.add_vehicle(weight=10, volume=10, shift=(0, RETURN - 1))

    report = day.build().validate(solution_of(route_of(0, 1, 0, 1)))

    assert report.broken_rules() == {RuleId.BR_20}


@pytest.mark.parametrize(
    ("pinned_driver", "expected"),
    [
        pytest.param(0, {RuleId.BR_20}, id="pinned to the rostered driver"),
        pytest.param(1, {RuleId.BR_20, RuleId.FR_91}, id="pinned to the driver the route names"),
    ],
)
def test_given_a_driver_pin_on_a_mismatched_route_when_validated_then_judged_by_the_roster(
    pinned_driver: int, expected: set[RuleId]
) -> None:
    # The route names driver 1 on vehicle 0, whose rostered driver is 0. The pin, like the shift
    # limits, is judged by the rostered driver, not the one the route names.
    day = a_day(first={"pin": Pin(driver=pinned_driver)})
    day.add_vehicle(weight=10, volume=10, shift=SHIFT)

    report = day.build().validate(solution_of(route_of(0, 1, 0, 1)))

    assert report.broken_rules() == expected


# --- NFR-168: a solution exactly on a limit is accepted, and ADR-098's tolerance ---


@pytest.mark.parametrize(
    "case",
    [
        pytest.param(lambda: a_day(second={"window": (0, 210)}), id="service starts at window end"),
        pytest.param(lambda: a_day(first={"weight": 5}, second={"weight": 5}), id="weight"),
        pytest.param(lambda: a_day(first={"volume": 5}, second={"volume": 5}), id="volume"),
        pytest.param(lambda: a_day(shift=(0, RETURN)), id="return at shift end"),
    ],
)
def test_given_a_route_exactly_on_a_limit_when_validated_then_accepted(
    case: Callable[[], DayBuilder],
) -> None:
    assert case().build().validate(served_in_order(0, 1)).is_accepted


def test_given_a_tenth_and_a_fifth_of_a_kilo_on_three_tenths_when_validated_then_accepted() -> None:
    # 0.1 + 0.2 is 0.30000000000000004 in float64.
    problem = a_day(first={"weight": 0.1}, second={"weight": 0.2}, weight=0.3).build()

    assert problem.validate(served_in_order(0, 1)).is_accepted


def door_at_shift_end(excess: float) -> tuple[Problem, Solution]:
    # The vehicle ends at a second depot at point 100, where the door order is, so the door stop
    # and the return both fall at time 100, `excess` past the shift's end.
    day = DayBuilder()
    end = day.add_depot(100)
    day.add_vehicle(shift=(0, 100 - excess), end_depot=end)
    day.add_order(100, door=True, window=(0, 50))
    end_location = day.depots[end].location or 0
    return day.build(), solution_of(route_of(0, 0, 0, end=end_location))


def break_reserve_passed_by(excess: float) -> tuple[Problem, Solution]:
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(shift=(0, 21_600))
    day.add_order(9_450 + excess / 2)
    return day.build(), served_in_order(0)


def depot_closing_passed_by(excess: float) -> tuple[Problem, Solution]:
    day = a_day()
    day.set_depot_hours(closes=RETURN - excess)
    return day.build(), served_in_order(0, 1)


TOLERANCE_SITES: dict[
    str, tuple[Callable[[float], tuple[Problem, Solution]], frozenset[RuleId]]
] = {
    "BR-03 window end": (
        lambda excess: (
            a_day(second={"window": (0, 210 - excess)}).build(),
            served_in_order(0, 1),
        ),
        frozenset({RuleId.BR_03}),
    ),
    "BR-04 claimed start": (
        lambda excess: (a_day().build(), served_in_order(0, 1, planned=(100, 210 - excess))),
        frozenset({RuleId.BR_04}),
    ),
    "BR-05 weight": (
        lambda excess: (
            a_day(first={"weight": 5}, second={"weight": 5 + excess}).build(),
            served_in_order(0, 1),
        ),
        frozenset({RuleId.BR_05}),
    ),
    "BR-05 volume": (
        lambda excess: (
            a_day(first={"volume": 5}, second={"volume": 5 + excess}).build(),
            served_in_order(0, 1),
        ),
        frozenset({RuleId.BR_05}),
    ),
    "BR-06 shift end": (
        lambda excess: (a_day(shift=(0, RETURN - excess)).build(), served_in_order(0, 1)),
        frozenset({RuleId.BR_06}),
    ),
    "BR-46 depot closing": (depot_closing_passed_by, frozenset({RuleId.BR_46})),
    "BR-105 break reserve": (break_reserve_passed_by, frozenset({RuleId.BR_105})),
    # A door stop past its shift end is followed by a return past it too.
    "BR-119 door stop at shift end": (door_at_shift_end, frozenset({RuleId.BR_119, RuleId.BR_06})),
}


@pytest.mark.parametrize("site", sorted(TOLERANCE_SITES))
def test_given_a_limit_passed_within_the_tolerance_when_validated_then_accepted(
    site: str,
) -> None:
    case, _ = TOLERANCE_SITES[site]
    problem, solution = case(WITHIN_TOLERANCE)

    assert problem.validate(solution).violations == ()


@pytest.mark.parametrize("site", sorted(TOLERANCE_SITES))
def test_given_a_limit_passed_beyond_the_tolerance_when_validated_then_exactly_its_rule(
    site: str,
) -> None:
    case, expected = TOLERANCE_SITES[site]
    problem, solution = case(PAST_TOLERANCE)

    assert problem.validate(solution).broken_rules() == expected


@pytest.mark.parametrize("site", sorted(TOLERANCE_SITES))
def test_given_a_limit_met_exactly_when_validated_then_accepted(site: str) -> None:
    case, _ = TOLERANCE_SITES[site]
    problem, solution = case(0.0)

    assert problem.validate(solution).violations == ()


def test_given_a_shift_under_six_hours_when_return_in_last_45_minutes_then_accepted() -> None:
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(shift=(0, 21_599))
    day.add_order(9_451)

    assert day.build().validate(served_in_order(0)).is_accepted


def test_given_a_shift_short_of_six_hours_within_the_tolerance_when_validated_then_no_reserve() -> (
    None
):
    # ADR-098: the tolerance only ever relaxes a rule, so a shift a hair short of six hours is
    # under six hours, and no break is reserved.
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(shift=(0, 21_600 - WITHIN_TOLERANCE))
    day.add_order(9_451)

    assert day.build().validate(served_in_order(0)).is_accepted


@pytest.mark.parametrize(
    "length", [21_600, 21_600 + WITHIN_TOLERANCE], ids=["six hours", "a hair over six hours"]
)
def test_given_a_shift_of_six_hours_or_more_when_return_in_last_45_minutes_then_br_105(
    length: float,
) -> None:
    day = DayBuilder(breaks_reserved=True)
    day.add_vehicle(shift=(0, length))
    day.add_order(9_451)

    assert day.build().validate(served_in_order(0)).broken_rules() == {RuleId.BR_105}


def test_given_breaks_not_reserved_when_return_in_last_45_minutes_then_accepted() -> None:
    day = DayBuilder(breaks_reserved=False)
    day.add_vehicle(shift=(0, 21_600))
    day.add_order(9_451)

    assert day.build().validate(served_in_order(0)).is_accepted


# --- BR-03, BR-04, BR-122: how the validator times a route ---


def test_given_an_early_arrival_at_a_hard_window_when_timed_then_the_vehicle_waits() -> None:
    problem = a_day(first={"window": (150, 1_000)}).build()

    report = problem.validate(served_in_order(0, 1))

    timing = report.timings[0]
    assert report.is_accepted
    assert list(timing.arrival) == [100, 260]
    assert list(timing.start) == [150, 260]
    assert list(timing.departure) == [160, 270]
    assert timing.returns_at == 470


def test_given_a_route_with_no_stops_when_timed_then_accepted_with_nan_times() -> None:
    # ADR-113: a route that is not driven has no departure and no return.
    problem = a_day().build()

    report = problem.validate(solution_of(route_of(0, 0), dropped=frozenset({0, 1})))

    timing = report.timings[0]
    assert report.is_accepted
    assert math.isnan(timing.leaves_at)
    assert math.isnan(timing.returns_at)
    assert timing.start.size == timing.leg_seconds.size == 0


def test_given_a_stop_the_route_cannot_reach_when_timed_then_its_times_are_nan() -> None:
    day = a_day()
    stray = day.add_order(5_000, reachable=False)
    problem = day.build()

    report = problem.validate(served_in_order(0, stray, 1))

    timing = report.timings[0]
    assert report.broken_rules() == {RuleId.BR_14}
    for times in (timing.arrival, timing.start, timing.departure, timing.late):
        assert math.isnan(times[1])
    assert math.isnan(timing.leg_seconds[1])
    assert list(timing.arrival[[0, 2]]) == [100, 210]
    assert timing.returns_at == RETURN


def test_given_no_road_from_the_last_stop_to_the_end_when_timed_then_the_return_is_nan() -> None:
    problem, solution = no_road_back_to_the_end_depot()

    timing = problem.validate(solution).timings[0]

    assert list(timing.arrival) == [100, 210]
    assert math.isnan(timing.returns_at)
    assert math.isnan(timing.leg_seconds[-1])


def test_given_a_route_past_the_dates_end_when_timed_then_its_times_pass_the_day_length() -> None:
    # ADR-113: times are never capped; the core carries them as seconds from the date's start.
    day = DayBuilder()
    day.add_vehicle(shift=(DAY - 300, DAY))
    day.add_order(100, service=10)
    day.add_order(200, service=1_000)
    problem = day.build()

    report = problem.validate(served_in_order(0, 1))

    timing = report.timings[0]
    assert report.broken_rules() == {RuleId.BR_06}
    assert timing.departure[1] == DAY - 300 + 200 + 10 + 1_000
    assert timing.returns_at == DAY + 1_110


def test_given_a_route_when_timed_then_legs_carry_buffered_seconds_and_metres() -> None:
    problem, solution = feasible()

    timing = problem.validate(solution).timings[0]

    assert timing.leaves_at == 0
    assert list(timing.leg_seconds) == [100, 100, 200]
    assert list(timing.leg_metres) == [1_000, 1_000, 2_000]
    assert list(timing.late) == [0, 0]
    assert list(timing.outside_window) == [0, 0]


def test_given_claimed_starts_on_or_after_the_validators_when_validated_then_accepted() -> None:
    problem = a_day().build()

    assert problem.validate(served_in_order(0, 1, planned=(100, 210))).is_accepted
    assert problem.validate(served_in_order(0, 1, planned=(100, 250))).is_accepted


def test_given_a_claim_before_the_window_and_the_validators_start_when_validated_then_br03() -> (
    None
):
    problem, solution = claimed_start_before_window_opens()

    (violation,) = problem.validate(solution).violations

    assert (violation.rule, violation.order, violation.seconds) == (RuleId.BR_03, 0, 10)


def test_given_a_door_stop_reached_early_when_timed_then_served_on_arrival_without_waiting() -> (
    None
):
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100, door=True, window=(500, 600))
    problem = day.build()

    report = problem.validate(served_in_order(0))

    assert report.is_accepted
    assert report.timings[0].start[0] == 100
    assert report.timings[0].outside_window[0] == 400


def test_given_a_solver_planned_wait_at_a_door_stop_when_validated_then_retimed_not_rejected() -> (
    None
):
    # FR-403: the solver may plan a wait at a door stop; the validator serves it on arrival.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100, door=True, window=(500, 600))

    report = day.build().validate(served_in_order(0, planned=(500,)))

    assert report.is_accepted
    assert report.timings[0].start[0] == 100


def test_given_a_depot_opening_after_shift_start_when_timed_then_route_leaves_at_opening() -> None:
    day = DayBuilder()
    day.set_depot_hours(opens=50)
    day.add_vehicle()
    day.add_order(100)

    report = day.build().validate(served_in_order(0))

    assert report.is_accepted
    assert report.timings[0].leaves_at == 50


def test_given_a_departure_allowance_when_timed_then_the_route_leaves_that_late() -> None:
    day = DayBuilder(departure_allowance=600)
    day.add_vehicle(shift=(1_000, 20_000))
    day.add_order(100)

    report = day.build().validate(served_in_order(0))

    assert report.is_accepted
    assert report.timings[0].leaves_at == 1_600


def test_given_an_allowance_ending_before_the_depot_opens_when_timed_then_leaves_at_opening() -> (
    None
):
    day = DayBuilder(departure_allowance=60)
    day.set_depot_hours(opens=500)
    day.add_vehicle()
    day.add_order(100)

    report = day.build().validate(served_in_order(0))

    assert report.timings[0].leaves_at == 500


def test_given_an_allowance_and_a_six_hour_shift_when_timed_then_the_break_is_still_reserved() -> (
    None
):
    # ADR-121: the allowance moves the departure, never the shift, so a 6-hour shift still
    # reserves its 45 minutes (BR-105) and a return in them breaks it.
    six_hours = 6 * 3_600.0
    day = DayBuilder(departure_allowance=600, breaks_reserved=True)
    day.add_vehicle(shift=(0, six_hours))
    day.add_order(six_hours / 2 - 400)

    report = day.build().validate(served_in_order(0))

    assert {violation.rule for violation in report.violations} == {RuleId.BR_105}


# --- NFR-194: leave-at-door stops, in an instance that also has binding windows ---


def door_day(*, door_window: tuple[float, float], shift: tuple[float, float] = SHIFT) -> Problem:
    day = DayBuilder()
    day.add_vehicle(shift=shift)
    day.add_order(100, service=10, window=(100, 110))
    day.add_order(200, door=True, window=door_window)
    return day.build()


def test_given_a_door_stop_late_within_shift_and_date_when_validated_then_accepted() -> None:
    report = door_day(door_window=(0, 50)).validate(served_in_order(0, 1))

    assert report.is_accepted
    assert report.timings[0].outside_window[1] == 210 - 50


def test_given_a_door_stop_early_within_shift_and_date_when_validated_then_accepted() -> None:
    report = door_day(door_window=(800, 900)).validate(served_in_order(0, 1))

    assert report.is_accepted
    assert report.timings[0].outside_window[1] == 800 - 210


def test_given_a_door_stop_outside_its_shift_when_validated_then_rejected() -> None:
    report = door_day(door_window=(0, 50), shift=(0, 200)).validate(served_in_order(0, 1))

    assert report.broken_rules() == {RuleId.BR_119, RuleId.BR_06}


def test_given_a_hard_window_beside_door_stops_when_missed_then_still_rejected() -> None:
    report = door_day(door_window=(0, 50)).validate(served_in_order(1, 0))

    assert report.broken_rules() == {RuleId.BR_03}


# --- drops, routes with no stops, skipped stops and indices past the problem ---


def test_given_a_pinned_order_dropped_when_validated_then_accepted() -> None:
    problem = a_day(first={"pin": Pin(vehicle=0)}).build()

    solution = Solution(routes=served_in_order(1).routes, dropped=frozenset({0}))

    assert problem.validate(solution).is_accepted


def test_given_an_order_removed_by_a_dispatcher_served_again_when_validated_then_accepted() -> None:
    # BR-95: a new solve may serve an order the dispatcher took off the routes.
    day = a_day()
    day.removed_by_dispatcher.add(0)

    assert day.build().validate(served_in_order(0, 1)).is_accepted


def test_given_excluded_orders_left_off_the_dropped_list_when_validated_then_accepted() -> None:
    day = a_day()
    day.add_order(None)
    day.add_order(150, reachable=False)

    assert day.build().validate(served_in_order(0, 1)).is_accepted


def test_given_a_route_with_no_stops_when_validated_then_accepted_and_untimed() -> None:
    problem = a_day().build()
    solution = solution_of(route_of(0, 0), dropped=frozenset({0, 1}))

    report = problem.validate(solution)

    assert report.is_accepted
    assert len(report.timings[0].leg_seconds) == 0


def test_given_an_unroutable_stop_when_timed_then_skipped_and_later_stops_still_checked() -> None:
    day = a_day(second={"window": (0, 150)})
    hidden = day.add_order(None)

    report = day.build().validate(served_in_order(0, hidden, 1))

    assert report.broken_rules() == {RuleId.BR_14, RuleId.BR_03}
    assert [v.order for v in report.violations if v.rule is RuleId.BR_14] == [hidden]


@pytest.mark.parametrize(
    ("route", "match"),
    [
        pytest.param(route_of(5, 0, 0), r"routes\[0\]\.vehicle 5 is not one of 1$", id="vehicle"),
        pytest.param(route_of(0, 5, 0), r"routes\[0\]\.driver 5 is not one of 1$", id="driver"),
        pytest.param(
            route_of(0, 0, 0, start=99), r"routes\[0\]\.start 99 is not one of 3$", id="start"
        ),
        pytest.param(route_of(0, 0, 0, end=99), r"routes\[0\]\.end 99 is not one of 3$", id="end"),
        pytest.param(route_of(0, 0, 9), r"routes\[0\]\.stops\[0\] 9 is not one of 2$", id="stop"),
    ],
)
def test_given_an_index_past_the_problem_when_validated_then_refused_naming_it(
    route: Route, match: str
) -> None:
    with pytest.raises(InvalidSolutionError, match=match):
        a_day().build().validate(Solution(routes=(route,), dropped=frozenset({1})))


def test_given_a_dropped_index_past_the_problem_when_validated_then_refused() -> None:
    with pytest.raises(InvalidSolutionError, match=r"dropped order 9 is not one of 2$"):
        a_day().build().validate(Solution(routes=(), dropped=frozenset({0, 1, 9})))
