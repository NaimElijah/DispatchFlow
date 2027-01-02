"""The OR-Tools solver drops what doesn't fit instead of failing (BR-54, BR-55, FR-18, FR-223).

The file also covers pins (FR-91), the fixed vehicle cost (FR-21) and the stall limit (ADR-194).
Drop reasons are read through `Problem.explain_drop` on the solver's own solution, the path the
product takes. Each solution passes the validator, but for the one test that reads only `reached`.
Every search is given a solution limit, never a wall clock (NFR-82).
"""

import pytest

from dispatchflow_optimizer.adapters.outbound.solvers.ortools import solver as solver_module
from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import SearchResult, SolutionLimit, Solver
from dispatchflow_optimizer.domain.drops import (
    Capacity,
    Displaced,
    DropReason,
    MissingLocation,
    PinNotHonoured,
    Shift,
    TimeWindow,
)
from dispatchflow_optimizer.domain.problem import Pin, Problem
from tests.domain.builders import DayBuilder

BUDGET = SolutionLimit(100)
SEED = 7


def solve(problem: Problem) -> SearchResult:
    solver: Solver = OrToolsSolver()
    return solver.solve(problem, None, BUDGET, SEED)


def served(result: SearchResult) -> set[int]:
    return {stop for route in result.solution.routes for stop in route.stops}


def solve_and_assert_accepted(problem: Problem) -> SearchResult:
    result = solve(problem)
    report = problem.validate(result.solution)
    assert report.is_accepted, report.violations
    return result


def drop_reasons(problem: Problem, result: SearchResult) -> dict[int, DropReason]:
    return {
        order: problem.explain_drop(order, result.solution) for order in result.solution.dropped
    }


def test_given_an_order_heavier_than_every_vehicle_when_solved_then_dropped_for_capacity_with_its_weight_and_the_largest_capacity() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The demo's fact (FR-144): the order's weight and the largest capacity it was compared with.
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=100)
    day.add_vehicle(weight=50, volume=100)
    light = day.add_order(100, weight=10)
    heavy = day.add_order(200, weight=120)
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert served(result) == {light}
    assert drop_reasons(problem, result) == {
        heavy: Capacity(
            weight_kg=120,
            volume_l=1.0,
            largest_weight_capacity_kg=100,
            largest_volume_capacity_l=100,
        )
    }


def test_given_a_window_no_vehicle_can_reach_when_solved_then_dropped_for_time_window() -> None:
    # The order is 500 s from the depot and closes at 400.
    day = DayBuilder()
    day.add_vehicle()
    reachable = day.add_order(100)
    late = day.add_order(500, window=(0, 400))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert served(result) == {reachable}
    assert drop_reasons(problem, result) == {late: TimeWindow(window_end=400, earliest_arrival=500)}


def test_given_a_round_trip_past_every_shift_when_solved_then_dropped_for_shift() -> None:
    # Depot to 600 s and back is 1,200 s, past the shift's end at 1,000.
    day = DayBuilder()
    day.add_vehicle(shift=(0, 1_000))
    near = day.add_order(100)
    far = day.add_order(600)
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert served(result) == {near}
    assert drop_reasons(problem, result) == {far: Shift(latest_return=1_000, earliest_return=1_200)}


def test_given_room_for_one_of_two_orders_when_solved_then_priority_one_served_and_priority_five_dropped() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # BR-54: the priority-5 order is the nearer one, so only the priority-1 order's larger penalty,
    # not its detour, keeps it on the route. The order with no location has no node, so every order
    # after it has a node of another number. Read by node number, the unlocated order's priority 1
    # would fall on the priority-5 order and keep that one instead.
    day = DayBuilder()
    day.add_vehicle(weight=100)
    unlocated = day.add_order(None, priority=1)
    low = day.add_order(100, weight=60, priority=5)
    high = day.add_order(5_000, weight=60, priority=1)
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert served(result) == {high}
    assert drop_reasons(problem, result) == {unlocated: MissingLocation(), low: Displaced()}


def test_given_an_order_that_fits_alone_but_not_with_the_others_when_solved_then_displaced() -> (
    None
):
    day = DayBuilder()
    day.add_vehicle(weight=100)
    for at in (100, 200, 300):
        day.add_order(at, weight=40)
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert len(served(result)) == 2
    assert list(drop_reasons(problem, result).values()) == [Displaced()]


def two_far_apart_orders(fixed_vehicle_cost: float) -> Problem:
    """Two vehicles, each at its own depot beside one order, the depots 2,000 s apart."""
    day = DayBuilder(fixed_vehicle_cost=fixed_vehicle_cost)
    west = day.add_depot(-1_000)
    east = day.add_depot(1_000)
    day.add_vehicle(start_depot=west, end_depot=west)
    day.add_vehicle(start_depot=east, end_depot=east)
    day.add_order(-990)
    day.add_order(990)
    return day.build()


def test_given_a_large_fixed_vehicle_cost_when_solved_then_one_vehicle_serves_both_orders() -> None:
    # FR-21: two routes cost 40 s of travel, one about 3,980 s. A vehicle costing 100,000 s
    # makes one route cheaper; with no fixed cost, two routes are.
    costly = two_far_apart_orders(fixed_vehicle_cost=100_000)
    free = two_far_apart_orders(fixed_vehicle_cost=0)

    with_cost = solve_and_assert_accepted(costly)
    without = solve_and_assert_accepted(free)

    assert len(with_cost.solution.routes) == 1
    assert served(with_cost) == {0, 1}
    assert len(without.solution.routes) == 2


def test_given_an_order_pinned_to_the_second_vehicle_when_solved_then_it_rides_there() -> None:
    # FR-91: the second vehicle's depot is 5,000 s away, so only the pin puts the order on it. The
    # order with no location has no node, so the pinned order's node has another number.
    day = DayBuilder()
    far = day.add_depot(5_000)
    day.add_vehicle()
    second = day.add_vehicle(start_depot=far, end_depot=far)
    day.add_order(None)
    order = day.add_order(100, pin=Pin(vehicle=second))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert {route.vehicle: route.stops for route in result.solution.routes} == {second: (order,)}


def test_given_an_order_pinned_to_a_vehicle_behind_one_that_is_out_when_solved_then_it_rides_there() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The first vehicle's depot has no location, so the model numbers the other two 0 and 1.
    day = DayBuilder()
    nowhere = day.add_depot(None)
    far = day.add_depot(5_000)
    day.add_vehicle(start_depot=nowhere, end_depot=nowhere)
    day.add_vehicle()
    third = day.add_vehicle(start_depot=far, end_depot=far)
    order = day.add_order(100, pin=Pin(vehicle=third))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert {route.vehicle: route.stops for route in result.solution.routes} == {third: (order,)}


def test_given_an_order_pinned_to_a_driver_whose_index_differs_from_their_vehicles_when_solved_then_it_rides_with_them() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The first driver has no vehicle, so each vehicle's driver has a number unlike the vehicle's.
    day = DayBuilder()
    day.add_driver()
    far = day.add_depot(5_000)
    day.add_vehicle()
    second = day.add_vehicle(start_depot=far, end_depot=far)
    driver = day.vehicles[second].driver
    assert driver is not None
    assert driver != second
    order = day.add_order(100, pin=Pin(driver=driver))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert {route.vehicle: route.stops for route in result.solution.routes} == {second: (order,)}


def test_given_an_order_pinned_to_the_second_vehicles_driver_when_solved_then_it_rides_there() -> (
    None
):
    day = DayBuilder()
    far = day.add_depot(5_000)
    day.add_vehicle()
    second = day.add_vehicle(start_depot=far, end_depot=far)
    driver = day.vehicles[second].driver
    assert driver is not None
    order = day.add_order(100, pin=Pin(driver=driver))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert {route.vehicle: route.stops for route in result.solution.routes} == {second: (order,)}


def test_given_an_order_pinned_to_an_excluded_vehicle_when_solved_then_dropped_with_pin_not_honoured() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The second vehicle's depot has no location, so it is out; the first could serve the order.
    day = DayBuilder()
    nowhere = day.add_depot(None)
    day.add_vehicle()
    out = day.add_vehicle(start_depot=nowhere, end_depot=nowhere)
    order = day.add_order(100, pin=Pin(vehicle=out))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert result.solution.routes == ()
    assert drop_reasons(problem, result) == {
        order: PinNotHonoured(Pin(vehicle=out), target_out=True)
    }


def test_given_an_order_pinned_to_a_driver_with_no_vehicle_when_solved_then_dropped_with_pin_not_honoured() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    day = DayBuilder()
    day.add_vehicle()
    idle = day.add_driver()
    order = day.add_order(100, pin=Pin(driver=idle))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert result.solution.routes == ()
    assert drop_reasons(problem, result) == {
        order: PinNotHonoured(Pin(driver=idle), target_out=True)
    }


def test_given_a_pinned_vehicle_too_small_for_the_order_when_solved_then_dropped_not_moved() -> (
    None
):
    # The pin is honoured by dropping, never by moving the order to a vehicle that could carry it.
    day = DayBuilder()
    day.add_vehicle(weight=100)
    small = day.add_vehicle(weight=10)
    order = day.add_order(100, weight=50, pin=Pin(vehicle=small))
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert result.solution.routes == ()
    assert drop_reasons(problem, result) == {
        order: PinNotHonoured(Pin(vehicle=small), target_out=False)
    }


def test_given_a_stall_limit_of_no_failures_when_solved_then_the_first_solution_still_returns(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    # ADR-194: the stall limit only cuts a search short; it never ends one before its first
    # solution, which would fail the solve as NO_SOLUTION_WITHIN_BUDGET.
    monkeypatch.setattr(solver_module, "STALL_FAILURES", 0)
    day = DayBuilder()
    day.add_vehicle()
    order = day.add_order(100)
    problem = day.build()

    result = solve_and_assert_accepted(problem)

    assert served(result) == {order}


def test_given_a_day_that_keeps_improving_when_solved_then_the_stall_count_restarts_at_each_solution(  # noqa: E501 -- the case in full
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    # ADR-194 decision 1: counted from the first solution alone, the limit would end this search
    # early, while each new solution still comes well within it.
    monkeypatch.setattr(solver_module, "STALL_FAILURES", 100)
    day = DayBuilder()
    day.add_vehicle(weight=60)
    day.add_vehicle(weight=60)
    for order, at in enumerate((100, -250, 400, -550, 700, -850, 1_000, -1_150)):
        day.add_order(at, weight=10 + 3 * order, priority=1 + order % 5)

    result = OrToolsSolver().solve(day.build(), None, SolutionLimit(200), SEED)

    assert result.reached == SolutionLimit(200)
