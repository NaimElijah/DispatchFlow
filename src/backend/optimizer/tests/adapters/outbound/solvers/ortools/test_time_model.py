"""The OR-Tools solver plans within windows, shifts, depot hours and the break reserve (#166).

Every search stops at its first solution (NFR-82). On a day of tight windows that is often the only
feasible one, so guided local search never counts a second and would never reach a larger solution
limit (ADR-184, ADR-188). The first solution is enough to show that the model lets through only
routes the validator accepts. A day that can't be served whole still fails until drops arrive
(#176).
"""

import pytest
from hypothesis import given, seed
from hypothesis import strategies as st

from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import (
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
    Solver,
)
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel
from tests.adapters.outbound.solvers.ortools.test_solver import SEED, assert_accepted, served
from tests.domain.builders import DAY, DayBuilder
from tests.domain.properties import PROPERTY_SEED, PROPERTY_SETTINGS, points, travel_models

HOUR = 3_600.0
BREAK_RESERVE = 45 * 60.0
FIRST_SOLUTION = SolutionLimit(1)


def solve(problem: Problem) -> SearchResult:
    solver: Solver = OrToolsSolver()
    return solver.solve(problem, None, FIRST_SOLUTION, SEED)


def test_given_a_window_that_forces_the_stop_order_when_solved_then_served_inside_it() -> None:
    # On a line, 100 then 200 is the natural order; the windows make 200 come first.
    day = DayBuilder()
    day.vehicle()
    later = day.order(100, window=(400, 1_000))
    first = day.order(200, window=(150, 250))
    problem = day.build()

    result = solve(problem)

    assert [route.stops for route in result.solution.routes] == [(first, later)]
    report = problem.validate(result.solution)
    assert report.accepted, report.violations
    assert tuple(report.timings[0].start) == (200, 400)


def test_given_a_shift_too_short_for_both_orders_when_solved_then_two_routes_accepted() -> None:
    # One route to both ends of the line takes 1,200 s; each shift is 700 s.
    day = DayBuilder()
    day.vehicle(shift=(0, 700))
    day.vehicle(shift=(0, 700))
    day.order(300)
    day.order(-300)
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    assert served(result.solution) == {0, 1}
    assert_accepted(problem, result.solution)


def test_given_breaks_reserved_and_a_seven_hour_shift_when_solved_then_back_45_minutes_early() -> (
    None
):
    # One route to both orders is back at 24,000 s, inside the 25,200 s shift but past its last 45
    # minutes, which BR-105 reserves. So each order gets a vehicle of its own.
    seven_hours = 7 * HOUR
    day = DayBuilder(breaks_reserved=True)
    day.vehicle(shift=(0, seven_hours))
    day.vehicle(shift=(0, seven_hours))
    day.order(6_000)
    day.order(-6_000)
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    report = problem.validate(result.solution)
    assert report.accepted, report.violations
    assert all(timing.returns_at <= seven_hours - BREAK_RESERVE for timing in report.timings)


def test_given_a_depot_opening_after_the_shift_starts_when_solved_then_leaves_at_opening() -> None:
    # Both vehicles stand at the same point. The first's depot opens at 500, too late for the order
    # due by 300, so only the second, whose depot keeps no hours, can serve it. The second's shift
    # ends at 400, before the other order's window opens, so the first must serve that one.
    day = DayBuilder()
    day.depot_hours(opens=500)
    open_all_day = day.depot(0)
    late = day.vehicle()
    early = day.vehicle(shift=(0, 400), start_depot=open_all_day, end_depot=open_all_day)
    due_early = day.order(100, window=(0, 300))
    due_late = day.order(100, window=(600, 900))
    problem = day.build()

    result = solve(problem)

    routes = {route.vehicle: route.stops for route in result.solution.routes}
    assert routes == {early: (due_early,), late: (due_late,)}
    report = problem.validate(result.solution)
    assert report.accepted, report.violations
    timings = {
        route.vehicle: timing
        for route, timing in zip(result.solution.routes, report.timings, strict=True)
    }
    assert timings[late].leaves_at == 500


def test_given_the_starting_buckets_and_buffer_when_solved_then_the_retimed_routes_pass() -> None:
    # FR-321's peaks at 1.3 and FR-227's 10 % buffer: the validator re-times each peak leg at 1.43
    # times its base duration. The first vehicle's round trip to the order is 2,000 s on base
    # durations, inside its 2,200 s shift, but 2,860 s re-timed. The second's costs more, from a
    # depot 300 s further away, and its shift lasts all day. A search on base durations takes the
    # cheaper first vehicle, which the validator then finds back late; one on the upper bound
    # (FR-322, ADR-048) must take the second.
    travel = TravelTimeModel(
        buckets=(
            TravelBucket(7 * HOUR, 9.5 * HOUR, 1.3),
            TravelBucket(15.5 * HOUR, 18.5 * HOUR, 1.3),
        ),
        off_peak_factor=1.0,
        buffer=0.1,
    )
    day = DayBuilder(travel=travel)
    farther = day.depot(-300)
    day.vehicle(shift=(7 * HOUR, 7 * HOUR + 2_200))
    all_day = day.vehicle(shift=(7 * HOUR, DAY), start_depot=farther, end_depot=farther)
    day.order(1_000)
    problem = day.build()

    result = solve(problem)

    assert [route.vehicle for route in result.solution.routes] == [all_day]
    assert_accepted(problem, result.solution)


def test_given_a_vehicle_too_late_for_its_own_depot_drive_when_solved_then_another_serves() -> None:
    # The first vehicle's end depot is 2,000 s away and its shift lasts 1,000 s, so even an empty
    # route breaks it. It stays out of the model rather than making every day infeasible.
    day = DayBuilder()
    far = day.depot(2_000)
    day.vehicle(shift=(0, 1_000), end_depot=far)
    other = day.vehicle()
    day.order(100)
    problem = day.build()

    result = solve(problem)

    assert [route.vehicle for route in result.solution.routes] == [other]
    assert_accepted(problem, result.solution)


def test_given_a_window_no_vehicle_reaches_when_solved_then_no_solution_until_drops() -> None:
    # The order is 500 s away and closes at 400: no route serves it, and until drops arrive (#176)
    # the whole day fails.
    day = DayBuilder()
    day.vehicle()
    day.order(500, window=(0, 400))

    with pytest.raises(SearchFailedError) as failure:
        solve(day.build())

    assert failure.value.kind is SearchFailure.NO_SOLUTION_WITHIN_BUDGET


@st.composite
def timed_days(draw: st.DrawFn) -> Problem:
    """A day with drawn windows, shifts, depot hours, a break reserve and a departure allowance.

    Nothing guarantees it can be served, so it may get no solution.
    """
    day = DayBuilder(
        travel=draw(travel_models()),
        breaks_reserved=draw(st.booleans()),
        departure_allowance=draw(st.floats(min_value=0, max_value=1_800, allow_nan=False)),
    )
    if draw(st.booleans()):
        opens = draw(st.floats(min_value=0, max_value=20_000, allow_nan=False))
        closes = draw(st.floats(min_value=opens + 1, max_value=DAY, allow_nan=False))
        day.depot_hours(opens=opens, closes=closes)
    for _ in range(draw(st.integers(min_value=1, max_value=3))):
        shift_start = draw(st.floats(min_value=0, max_value=40_000, allow_nan=False))
        length = draw(st.floats(min_value=600, max_value=12 * HOUR, allow_nan=False))
        day.vehicle(shift=(shift_start, min(shift_start + length, DAY)))
    for _ in range(draw(st.integers(min_value=1, max_value=6))):
        window_start = draw(st.floats(min_value=0, max_value=60_000, allow_nan=False))
        width = draw(st.floats(min_value=1, max_value=20_000, allow_nan=False))
        door = draw(st.booleans())
        day.order(
            draw(points),
            service=draw(st.floats(min_value=0, max_value=900, allow_nan=False)),
            window=(window_start, min(window_start + width, DAY)),
            door=door,
        )
    return day.build()


@PROPERTY_SETTINGS
@seed(PROPERTY_SEED)
@given(problem=timed_days())
def test_given_any_timed_day_when_solved_then_its_solution_is_accepted_or_none_found(
    problem: Problem,
) -> None:
    # NFR-171: whatever the solver returns, the validator accepts, on any travel model.
    try:
        result = solve(problem)
    except SearchFailedError as error:
        assert error.kind is SearchFailure.NO_SOLUTION_WITHIN_BUDGET
        return

    assert served(result.solution) == set(range(len(problem.orders.exclusion)))
    assert_accepted(problem, result.solution)
