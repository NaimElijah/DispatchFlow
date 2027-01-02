"""The OR-Tools solver plans within windows, shifts, depot hours and the break reserve.

Every search is given a solution limit (NFR-82). Most take the first solution, which is enough to
show that the model lets through only routes the validator accepts. Where the first solution may
drop an order that fits, a test that needs that order served searches past it (ADR-194). What
doesn't fit is dropped.
"""

import math
from typing import Any

import pytest
from hypothesis import given, seed
from hypothesis import strategies as st

from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import (
    SearchResult,
    SolutionLimit,
    Solver,
)
from dispatchflow_optimizer.domain.drops import Displaced, DropReason, Shift
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel
from tests.adapters.outbound.solvers.ortools.test_solver import SEED, assert_accepted, served
from tests.domain.builders import DAY, DayBuilder
from tests.domain.properties import PROPERTY_SEED, PROPERTY_SETTINGS, points, travel_models

HOUR = 3_600.0
BREAK_RESERVE = 45 * 60.0
FIRST_SOLUTION = SolutionLimit(1)
SEARCH = SolutionLimit(10)
LATE_SLACK = 1_800.0
"""The least a planted window or shift runs past its planted time, so a short search serves every
order. With none, the search left an order out on 6 of 400 planted days (#395)."""


def solve(problem: Problem) -> SearchResult:
    solver: Solver = OrToolsSolver()
    return solver.solve(problem, None, FIRST_SOLUTION, SEED)


def search_past_first_solution(problem: Problem) -> SearchResult:
    """Searches past the first solution, which may drop an order a short search serves.

    With every order droppable, path cheapest arc's first solution leaves out an order whose
    next arc doesn't fit; ten solutions served every one of 2,000 planted days (ADR-194).
    """
    solver: Solver = OrToolsSolver()
    return solver.solve(problem, None, SEARCH, SEED)


def a_day_to_an_end_depot(
    *, shift: tuple[float, float] = (0.0, DAY), **day_settings: Any
) -> DayBuilder:
    """One vehicle from the depot at 0 to an end depot at 1,000, so one direction is cheapest."""
    day = DayBuilder(**day_settings)
    end = day.add_depot(1_000)
    day.add_vehicle(shift=shift, end_depot=end)
    return day


def add_fallback_vehicle(day: DayBuilder, at: float = -50) -> int:
    """A vehicle with no bound, from a depot at `at` and back, added before the one a test bounds.

    The first solution gives a single order to the vehicle added last, unless its bounds forbid it
    (checked by removing them). So when a test bounds that one, its answer shows the bound held.
    """
    depot = day.add_depot(at)
    return day.add_vehicle(start_depot=depot, end_depot=depot)


def routes_of(result: SearchResult) -> dict[int, tuple[int, ...]]:
    return {route.vehicle: route.stops for route in result.solution.routes}


def solve_and_get_drop_reasons(problem: Problem) -> dict[int, DropReason]:
    """Solves, asserts the validator accepts, and gives each dropped order its reason."""
    solution = solve(problem).solution
    assert_accepted(problem, solution)
    return {order: problem.explain_drop(order, solution) for order in solution.dropped}


def test_given_a_window_that_forces_the_stop_order_when_solved_then_served_inside_it() -> None:
    # Toward the end depot, 100 then 200 is strictly cheapest; the windows make 200 come first.
    day = a_day_to_an_end_depot()
    later = day.add_order(100, window=(400, 1_000))
    first = day.add_order(200, window=(150, 250))
    problem = day.build()

    result = search_past_first_solution(problem)

    assert routes_of(result) == {0: (first, later)}
    assert_accepted(problem, result.solution)


def test_given_a_shift_too_short_for_both_orders_when_solved_then_two_routes_accepted() -> None:
    # Toward the end depot, one route through both orders is strictly cheapest: 1,000 s of travel
    # against 2,000 s for two routes. With 400 s of service each it takes 1,800 s, past each
    # vehicle's 1,500 s shift, so each order gets a route of its own.
    day = a_day_to_an_end_depot(shift=(0, 1_500))
    end = day.vehicles[0].end_depot
    day.add_vehicle(shift=(0, 1_500), end_depot=end)
    day.add_order(300, service=400)
    day.add_order(600, service=400)
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    assert served(result.solution) == {0, 1}
    assert_accepted(problem, result.solution)


def test_given_breaks_reserved_and_a_seven_hour_shift_when_solved_then_back_45_minutes_early() -> (
    None
):
    # Toward an end depot 10,000 s away, one route through both orders is strictly cheapest. With
    # 7,000 s of service each it is back at 24,000 s: inside the 25,200 s shift, but past its last
    # 45 minutes, which BR-105 reserves. So each order gets a vehicle of its own.
    seven_hours = 7 * HOUR
    day = DayBuilder(breaks_reserved=True)
    end = day.add_depot(10_000)
    day.add_vehicle(shift=(0, seven_hours), end_depot=end)
    day.add_vehicle(shift=(0, seven_hours), end_depot=end)
    day.add_order(4_000, service=7_000)
    day.add_order(6_000, service=7_000)
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    assert_accepted(problem, result.solution)


def test_given_a_depot_opening_after_an_early_window_when_solved_then_the_open_depots_vehicle_serves_it() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # Both vehicles stand at the same point. The first's depot opens at 500, too late for the order
    # due by 300, so only the second, whose depot keeps no hours, can serve it. The second's shift
    # ends at 400, before the other order's window opens, so the first must serve that one.
    day = DayBuilder()
    day.set_depot_hours(opens=500)
    open_all_day = day.add_depot(0)
    late = day.add_vehicle()
    early = day.add_vehicle(shift=(0, 400), start_depot=open_all_day, end_depot=open_all_day)
    due_early = day.add_order(100, window=(0, 300))
    due_late = day.add_order(100, window=(600, 900))
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {early: (due_early,), late: (due_late,)}
    assert_accepted(problem, result.solution)


def test_given_the_starting_buckets_and_buffer_when_solved_then_the_retimed_routes_pass() -> None:
    # FR-321's peaks at 1.3 and FR-227's 10 % buffer: the validator re-times each peak leg at 1.43
    # times its base duration. The bound vehicle's round trip to the order is 2,000 s on base
    # durations, inside its 2,200 s shift, but 2,860 s re-timed. A search on base durations gives
    # it the order, which the validator then finds back late; one on the upper bound (FR-322,
    # ADR-048) must give the order to the fallback, whose shift lasts all day.
    travel = TravelTimeModel(
        buckets=(
            TravelBucket(7 * HOUR, 9.5 * HOUR, 1.3),
            TravelBucket(15.5 * HOUR, 18.5 * HOUR, 1.3),
        ),
        off_peak_factor=1.0,
        buffer=0.1,
    )
    day = DayBuilder(travel=travel)
    farther = day.add_depot(-300)
    all_day = day.add_vehicle(shift=(7 * HOUR, DAY), start_depot=farther, end_depot=farther)
    day.add_vehicle(shift=(7 * HOUR, 7 * HOUR + 2_200))
    day.add_order(1_000)
    problem = day.build()

    result = solve(problem)

    assert [route.vehicle for route in result.solution.routes] == [all_day]
    assert_accepted(problem, result.solution)


def test_given_a_vehicle_too_late_for_its_own_depot_drive_when_solved_then_another_serves() -> None:
    # The first vehicle's end depot is 2,000 s away and its shift lasts 1,000 s, so even an empty
    # route breaks it. It stays out of the model rather than making the whole model infeasible.
    day = DayBuilder()
    far = day.add_depot(2_000)
    day.add_vehicle(shift=(0, 1_000), end_depot=far)
    other = day.add_vehicle()
    day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert [route.vehicle for route in result.solution.routes] == [other]
    assert_accepted(problem, result.solution)


def test_given_an_end_depot_closing_before_the_round_trip_ends_when_solved_then_another_vehicle_serves() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = DayBuilder()
    closes_early = day.add_depot(0, closes=150)
    other = add_fallback_vehicle(day)
    day.add_vehicle(end_depot=closes_early)
    order = day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_service_that_makes_the_cheaper_order_miss_a_window_when_solved_then_the_order_is_reversed() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = a_day_to_an_end_depot()
    slow = day.add_order(100, service=300)
    due = day.add_order(200, window=(0, 250))
    problem = day.build()

    result = search_past_first_solution(problem)

    assert routes_of(result) == {0: (due, slow)}
    assert_accepted(problem, result.solution)


def test_given_a_departure_allowance_that_makes_a_vehicle_late_when_solved_then_another_serves() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The bound vehicle leaves at 250 and reaches the order at 350, past its window; at 150, with no
    # allowance, it would be in time.
    day = DayBuilder(departure_allowance=100)
    other = add_fallback_vehicle(day)
    day.add_vehicle(shift=(150, DAY))
    order = day.add_order(100, window=(0, 320))
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_window_of_only_the_second_of_the_arrival_when_solved_then_served() -> None:
    # The planted days below leave each window open for at least `LATE_SLACK`, so they can't see one
    # that the model opens a second late or closes a second early.
    day = DayBuilder()
    day.add_vehicle()
    order = day.add_order(100, window=(100, 100))
    problem = day.build()

    result = search_past_first_solution(problem)

    assert routes_of(result) == {0: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_window_closing_half_a_second_before_the_arrival_when_solved_then_another_vehicle_serves() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The bound vehicle arrives at 101; the fallback, from 50, at 51.
    day = DayBuilder()
    other = add_fallback_vehicle(day, at=50)
    day.add_vehicle()
    order = day.add_order(101, window=(0, 100.5))
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_window_opening_half_a_second_past_a_whole_second_when_solved_then_the_other_order_goes_first() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = a_day_to_an_end_depot()
    early = day.add_order(100, window=(200.5, 1_000))
    due = day.add_order(200, window=(0, 300))
    problem = day.build()

    result = search_past_first_solution(problem)

    assert routes_of(result) == {0: (due, early)}
    assert_accepted(problem, result.solution)


def test_given_a_shift_starting_half_a_second_late_when_solved_then_another_vehicle_serves() -> (
    None
):
    day = DayBuilder()
    other = add_fallback_vehicle(day, at=50)
    day.add_vehicle(shift=(0.5, DAY))
    order = day.add_order(100, window=(0, 100))
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_shift_ending_half_a_second_before_the_round_trip_returns_when_solved_then_another_vehicle_serves() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = DayBuilder()
    other = add_fallback_vehicle(day)
    day.add_vehicle(shift=(0, 199.5))
    order = day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_route_through_an_order_that_fills_the_shift_exactly_when_solved_then_served() -> (
    None
):
    day = a_day_to_an_end_depot(shift=(0, 1_000))
    order = day.add_order(500)
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {0: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_25_hour_date_and_a_window_in_its_last_hour_when_solved_then_served() -> None:
    # ADR-088: the date the clocks go back is 25 hours long.
    long_date = 90_000.0
    day = DayBuilder(day_length=long_date)
    day.add_vehicle(shift=(0, long_date))
    order = day.add_order(100, window=(88_000, long_date))
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {0: (order,)}
    assert_accepted(problem, result.solution)


def test_given_a_door_order_a_vehicle_reaches_after_its_window_when_solved_then_another_serves() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # ADR-188: a door window is hard in the model, though the validator would only charge it.
    day = DayBuilder()
    # The bound vehicle arrives at 200; the fallback, from 100, at 100.
    other = add_fallback_vehicle(day, at=100)
    day.add_vehicle()
    order = day.add_order(200, window=(0, 150), door=True)
    problem = day.build()

    result = solve(problem)

    assert routes_of(result) == {other: (order,)}
    assert_accepted(problem, result.solution)


def test_given_no_vehicle_with_time_for_a_route_when_solved_then_dropped_for_shift() -> None:
    # Depot to the order to the far depot is 2,000 s, past the shift's end, and so is the empty
    # route: no vehicle enters the model. The order is dropped, and the solve doesn't fail (FR-18).
    day = DayBuilder()
    far = day.add_depot(2_000)
    day.add_vehicle(shift=(0, 1_000), end_depot=far)
    order = day.add_order(100)

    assert solve_and_get_drop_reasons(day.build()) == {
        order: Shift(latest_return=1_000, earliest_return=2_000)
    }


def test_given_no_vehicle_with_time_for_a_route_and_no_routable_order_when_solved_then_an_empty_solution() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = DayBuilder()
    far = day.add_depot(2_000)
    day.add_vehicle(shift=(0, 1_000), end_depot=far)
    order = day.add_order(None)

    result = solve(day.build())

    assert result.solution.routes == ()
    assert result.solution.dropped == frozenset({order})
    assert result.reached == SolutionLimit(1)


@pytest.mark.parametrize(
    ("window", "door", "reason"),
    [
        # Nothing took these two orders' place; the explainer knows no nearer reason (ADR-188).
        pytest.param((100.2, 100.8), False, Displaced(), id="no whole second"),
        pytest.param((-900, -100), True, Displaced(), id="a door window before the date"),
        pytest.param(
            (DAY + 100, DAY + 500),
            False,
            Shift(latest_return=DAY, earliest_return=DAY + 200),
            id="after the date",
        ),
    ],
)
def test_given_a_window_with_no_whole_second_on_the_date_when_solved_then_dropped(
    window: tuple[float, float], door: bool, reason: DropReason
) -> None:
    # The domain accepts a window off the date (ADR-100), and the model can't hold an empty range;
    # ADR-188 decision 2 makes such a door order unservable. The order beside it is still served.
    day = DayBuilder()
    day.add_vehicle()
    order = day.add_order(100, window=window, door=door)
    day.add_order(200)

    assert solve_and_get_drop_reasons(day.build()) == {order: reason}


def test_given_two_times_each_a_microsecond_past_a_second_when_solved_then_no_route_the_validator_refuses() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # Each rounding gives up less than the validator's 1e-6 tolerance, but two on one route pass it:
    # B is reached at 250.0000018 after A. Rounding with no slack leaves no route.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100, window=(0, 100), service=50.0000009)
    day.add_order(200.0000009, window=(0, 250))

    assert list(solve_and_get_drop_reasons(day.build()).values()) == [Displaced()]


def test_given_a_date_longer_than_the_no_road_cost_when_solved_then_the_pair_stays_forbidden() -> (
    None
):
    # On a 150,000 s date a pair costing 100,000 s fits, so the model must forbid it another way.
    long_date = 150_000.0
    day = DayBuilder(day_length=long_date)
    day.add_vehicle(shift=(0, long_date))
    first = day.add_order(100, window=(0, 100))
    second = day.add_order(200, window=(0, long_date))
    day.remove_road(day.location_of(first), day.location_of(second))

    assert list(solve_and_get_drop_reasons(day.build()).values()) == [Displaced()]


@st.composite
def timed_days(draw: st.DrawFn) -> Problem:
    """A day with drawn windows, shifts, depot hours, a break reserve and a departure allowance.

    Nothing guarantees it can be served whole, so orders may be dropped.
    """
    day = DayBuilder(
        travel=draw(travel_models()),
        breaks_reserved=draw(st.booleans()),
        departure_allowance=draw(st.floats(min_value=0, max_value=1_800, allow_nan=False)),
    )
    if draw(st.booleans()):
        opens = draw(st.floats(min_value=0, max_value=20_000, allow_nan=False))
        closes = draw(st.floats(min_value=opens + 1, max_value=DAY, allow_nan=False))
        day.set_depot_hours(opens=opens, closes=closes)
    for _ in range(draw(st.integers(min_value=1, max_value=3))):
        shift_start = draw(st.floats(min_value=0, max_value=40_000, allow_nan=False))
        length = draw(st.floats(min_value=600, max_value=12 * HOUR, allow_nan=False))
        day.add_vehicle(shift=(shift_start, min(shift_start + length, DAY)))
    for _ in range(draw(st.integers(min_value=1, max_value=6))):
        window_start = draw(st.floats(min_value=0, max_value=60_000, allow_nan=False))
        width = draw(st.floats(min_value=1, max_value=20_000, allow_nan=False))
        door = draw(st.booleans())
        day.add_order(
            draw(points),
            service=draw(st.floats(min_value=0, max_value=900, allow_nan=False)),
            window=(window_start, min(window_start + width, DAY)),
            door=door,
        )
    return day.build()


@st.composite
def days_with_a_timed_plan(draw: st.DrawFn) -> Problem:
    """A day whose orders are planted on routes, each window drawn around its planted arrival.

    Each vehicle's route is drawn first, and timed on the search's upper bound from its shift's
    start. Each order's window then opens up to 3,000 s before the planted arrival and closes
    `LATE_SLACK` to `LATE_SLACK` + 3,000 s after it, and the shift ends as long after the planted
    return. The validator times no leg above the upper bound, so the planted routes are feasible,
    and the solver must find a solution that serves every order (NFR-172).
    """
    travel = draw(travel_models())
    day = DayBuilder(travel=travel)
    early = st.floats(min_value=0, max_value=3_000, allow_nan=False)
    late = st.floats(min_value=LATE_SLACK, max_value=LATE_SLACK + 3_000, allow_nan=False)
    for _ in range(draw(st.integers(min_value=1, max_value=3))):
        start = draw(st.floats(min_value=0, max_value=30_000, allow_nan=False))
        clock = float(math.ceil(start))
        here = 0.0
        for _ in range(draw(st.integers(min_value=1, max_value=3))):
            there = draw(points)
            clock += math.ceil(travel.longest_buffered_time(abs(there - here)))
            service = draw(st.floats(min_value=0, max_value=600, allow_nan=False))
            day.add_order(
                there,
                service=service,
                window=(max(clock - draw(early), 0.0), clock + draw(late)),
            )
            clock += math.ceil(service)
            here = there
        clock += math.ceil(travel.longest_buffered_time(abs(here)))
        day.add_vehicle(shift=(start, clock + draw(late)))
    return day.build()


@PROPERTY_SETTINGS
@seed(PROPERTY_SEED)
@given(problem=days_with_a_timed_plan())
def test_given_any_day_with_a_timed_plan_when_solved_then_every_order_served_and_accepted(
    problem: Problem,
) -> None:
    result = search_past_first_solution(problem)

    assert served(result.solution) == set(range(len(problem.orders.exclusion)))
    assert_accepted(problem, result.solution)


@PROPERTY_SETTINGS
@seed(PROPERTY_SEED)
@given(problem=timed_days())
def test_given_any_timed_day_when_solved_then_its_solution_is_accepted(
    problem: Problem,
) -> None:
    # NFR-171: whatever the solver returns, the validator accepts, on every drawn travel model.
    result = solve(problem)

    assert_accepted(problem, result.solution)
