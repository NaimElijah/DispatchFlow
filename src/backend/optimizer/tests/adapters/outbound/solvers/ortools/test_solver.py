"""The OR-Tools solver routes a daily problem within each vehicle's capacity (BR-05, FR-17).

The file also covers which orders and vehicles enter the model, refused budgets, solver failures
and replay. Every search here but two is given a solution limit, never a wall clock, so a slow
machine gives the same answer (NFR-82). The two are the time-limit tests, which assert nothing the
clock decides (ADR-184, ADR-194).
"""

import importlib.metadata
import math

import pytest
from hypothesis import given, seed
from hypothesis import strategies as st

from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
    Solver,
    TimeLimit,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.domain.drops import Capacity, Displaced, DropReason
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution
from dispatchflow_optimizer.domain.travel_time import (
    MAX_BUFFER,
    MAX_FACTOR,
    TravelBucket,
    TravelTimeModel,
)
from tests.domain.builders import DAY, DayBuilder, LiveDay
from tests.domain.properties import PROPERTY_SEED, PROPERTY_SETTINGS, points, travel_models

BUDGET = SolutionLimit(100)
SEED = 7
# The tests state their own units, so a wrong conversion in the adapter can't pass with its own.
GRAMS_PER_KILOGRAM = 1_000
MILLILITRES_PER_LITRE = 1_000
EVERY_ORDER_SERVED = SolutionLimit(10)
"""A search long enough that a small day leaves out no order that fits: the first solution may drop
one (ADR-194 decision 3)."""


def solve(problem: Problem) -> SearchResult:
    # Typed as the port, so mypy checks the adapter against it.
    solver: Solver = OrToolsSolver()
    return solver.solve(problem, None, BUDGET, SEED)


def served(solution: Solution) -> set[int]:
    return {stop for route in solution.routes for stop in route.stops}


def assert_accepted(problem: Problem, solution: Solution) -> None:
    report = problem.validate(solution)
    assert report.is_accepted, report.violations


def solve_and_assert_accepted(problem: Problem) -> Solution:
    solution = solve(problem).solution
    assert_accepted(problem, solution)
    return solution


def drop_reasons(problem: Problem, solution: Solution) -> dict[int, DropReason]:
    return {order: problem.explain_drop(order, solution) for order in solution.dropped}


def test_given_the_solver_when_asked_its_name_and_version_then_ortools_and_the_installed_one() -> (
    None
):
    solver = OrToolsSolver()

    assert solver.name == "ortools"
    assert solver.version == importlib.metadata.version("ortools")


def test_given_orders_that_fit_one_vehicle_when_solved_then_one_route_the_validator_accepts() -> (
    None
):
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=100)
    orders = {day.add_order(at, weight=10, volume=10) for at in (100, 200, 300)}
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 1
    assert served(result.solution) == orders
    assert_accepted(problem, result.solution)


def test_given_more_weight_than_one_vehicle_carries_when_solved_then_two_routes_accepted() -> None:
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=1_000)
    day.add_vehicle(weight=100, volume=1_000)
    orders = {day.add_order(at, weight=60, volume=1) for at in (100, 200)}
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    assert served(result.solution) == orders
    assert_accepted(problem, result.solution)


def test_given_more_volume_than_one_vehicle_holds_when_solved_then_two_routes_accepted() -> None:
    day = DayBuilder()
    day.add_vehicle(weight=1_000, volume=100)
    day.add_vehicle(weight=1_000, volume=100)
    orders = {day.add_order(at, weight=1, volume=60) for at in (100, 200)}
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 2
    assert served(result.solution) == orders
    assert_accepted(problem, result.solution)


def test_given_a_load_exactly_on_capacity_when_solved_then_served() -> None:
    # 0.1 + 0.2 is 0.30000000000000004 in binary, a hair over 0.3, which the validator accepts
    # within its tolerance (NFR-168, ADR-098); a plain ceiling in grams, 300.00000000000006, would
    # make it 301 and refuse it.
    day = DayBuilder()
    day.add_vehicle(weight=0.3, volume=0.3)
    order = day.add_order(100, weight=0.1 + 0.2, volume=0.1 + 0.2)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == {order}
    assert_accepted(problem, result.solution)


def test_given_no_volume_limit_when_solved_then_volume_never_splits_a_route() -> None:
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=None)
    orders = {day.add_order(at, weight=1, volume=1_000_000) for at in (100, 200)}
    problem = day.build()

    result = solve(problem)

    assert len(result.solution.routes) == 1
    assert served(result.solution) == orders
    assert_accepted(problem, result.solution)


def test_given_an_iteration_budget_when_solved_then_unsupported_budget_error() -> None:
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)
    problem = day.build()

    with pytest.raises(UnsupportedBudgetError, match="ortools"):
        OrToolsSolver().solve(problem, None, IterationLimit(10), SEED)


@pytest.mark.parametrize(
    "budget",
    [
        TimeLimit(math.inf),
        TimeLimit(math.nan),
        TimeLimit(0),
        TimeLimit(-1),
        TimeLimit(1e300),
        TimeLimit(1e306),
        # Within the range check, but its milliseconds round to 2**63: only fits_in_int64 refuses
        # it.
        TimeLimit((2**63 - 1) / 1_000),
        SolutionLimit(0),
        SolutionLimit(-1),
        SolutionLimit(2**63),
    ],
    ids=repr,
)
def test_given_a_budget_not_finite_and_positive_in_int64_when_solved_then_unsupported_budget(
    budget: Budget,
) -> None:
    # The core never sends these: it sends only a time limit, which the contract holds to 1-60 s.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)

    with pytest.raises(UnsupportedBudgetError, match="ortools"):
        OrToolsSolver().solve(day.build(), None, budget, SEED)


def test_given_a_capacity_too_large_for_int64_when_solved_then_solver_failed() -> None:
    # A travel time can't get this far: the domain refuses one above int32 when it is built.
    day = DayBuilder()
    day.add_vehicle(weight=1e300)
    day.add_order(100)

    with pytest.raises(SearchFailedError) as failure:
        solve(day.build())

    assert failure.value.kind is SearchFailure.SOLVER_FAILED


@pytest.mark.parametrize("fixed_vehicle_cost", [2e18, 1e19], ids=["the penalty", "both"])
def test_given_a_drop_penalty_too_large_for_int64_when_solved_then_solver_failed(
    fixed_vehicle_cost: float,
) -> None:
    # The penalty grows from the fixed cost (BR-126): a cost inside int64 can give one past it.
    day = DayBuilder(fixed_vehicle_cost=fixed_vehicle_cost)
    day.add_vehicle()
    day.add_order(100, priority=1)

    with pytest.raises(SearchFailedError) as failure:
        solve(day.build())

    assert failure.value.kind is SearchFailure.SOLVER_FAILED


def test_given_the_overflow_day_at_the_largest_factors_and_buffer_when_solved_then_every_order_served() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # Under an off-peak factor of 4.5e16 this day's route passed int64 and the search never
    # returned. BR-138's limits keep a day's longest travel within int64 (ADR-193).
    day = DayBuilder(
        travel=TravelTimeModel(
            buckets=(TravelBucket(start=0, end=DAY / 2, factor=MAX_FACTOR),),
            off_peak_factor=MAX_FACTOR,
            buffer=MAX_BUFFER,
        )
    )
    day.add_vehicle()
    orders = {day.add_order(100), day.add_order(200)}
    problem = day.build()

    solution = OrToolsSolver().solve(problem, None, EVERY_ORDER_SERVED, SEED).solution

    assert_accepted(problem, solution)
    assert served(solution) == orders


def test_given_a_warm_start_when_solved_then_refused_as_not_built() -> None:
    day = DayBuilder()
    vehicle = day.add_vehicle()
    order = day.add_order(100)
    problem = day.build()
    start = Solution(
        routes=(Route(vehicle=vehicle, driver=0, start=0, end=0, stops=(order,)),),
        dropped=frozenset(),
    )

    with pytest.raises(NotImplementedError, match=r"^To Be Implemented\.$"):
        OrToolsSolver().solve(problem, start, BUDGET, SEED)


def test_given_a_reoptimization_problem_when_solved_then_refused_as_not_built() -> None:
    # Solved as a daily problem, a re-optimization would lose its locked stops and start times, and
    # a route that serves a locked stop breaks BR-10.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)
    problem = LiveDay(day, now=50).build()

    with pytest.raises(NotImplementedError, match=r"^To Be Implemented\.$"):
        OrToolsSolver().solve(problem, None, BUDGET, SEED)


def test_given_a_load_a_milligram_over_capacity_when_solved_then_one_order_displaced() -> None:
    # 0.299999 kg is 299.999 g. Adding the validator's 1 mg tolerance before flooring made it
    # 300 g, so OR-Tools packed 0.1 + 0.2 kg, which the validator then refused as BR-05.
    day = DayBuilder()
    day.add_vehicle(weight=0.299_999, volume=10)
    day.add_order(100, weight=0.1)
    day.add_order(200, weight=0.2)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert list(drop_reasons(problem, solution).values()) == [Displaced()]


def test_given_a_load_a_thousandth_of_a_millilitre_over_capacity_when_solved_then_one_order_displaced() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The volume twin of the milligram test: 0.299999 l is 299.999 ml, so adding the
    # validator's tolerance before flooring would make it 300 ml and pack 0.1 + 0.2 l.
    day = DayBuilder()
    day.add_vehicle(weight=10, volume=0.299_999)
    day.add_order(100, volume=0.1)
    day.add_order(200, volume=0.2)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert list(drop_reasons(problem, solution).values()) == [Displaced()]


def test_given_a_load_a_gram_over_capacity_when_solved_then_dropped_for_capacity() -> None:
    # Catches a weight capacity read a gram or more too large.
    day = DayBuilder()
    day.add_vehicle(weight=1.0, volume=10)
    order = day.add_order(100, weight=1.001)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert drop_reasons(problem, solution) == {order: Capacity(1.001, 1.0, 1.0, 10.0)}


def test_given_fractional_grams_over_capacity_when_solved_then_two_orders_displaced() -> None:
    # 3 x 0.4 g is 1.2 g on a 1 g vehicle. Each demand rounds up to 1 g; rounded down or to the
    # nearest gram, each would be 0 g, all three would be packed, and the validator would refuse.
    day = DayBuilder()
    day.add_vehicle(weight=0.001, volume=10)
    for at in (100, 200, 300):
        day.add_order(at, weight=0.000_4, volume=0.1)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert list(drop_reasons(problem, solution).values()) == [Displaced(), Displaced()]


def test_given_a_capacity_just_below_its_gram_in_binary_when_solved_then_an_equal_load_served() -> (
    None
):
    # 1.001 x 1,000 is 1000.9999999999999 in float64: floored without the slack, the capacity
    # would be 1,000 g and the 1,001 g order would not fit.
    day = DayBuilder()
    day.add_vehicle(weight=1.001, volume=10)
    order = day.add_order(100, weight=1.001)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == {order}
    assert_accepted(problem, result.solution)


def test_given_more_load_than_the_fleet_carries_when_solved_then_one_order_displaced() -> None:
    # The two orders outweigh the fleet: one is dropped, and the day still solves (FR-18).
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=1_000)
    day.add_order(100, weight=60)
    day.add_order(200, weight=60)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert list(drop_reasons(problem, solution).values()) == [Displaced()]


def test_given_a_volume_a_millilitre_over_capacity_when_solved_then_dropped_for_capacity() -> None:
    # Catches a volume capacity read a millilitre or more too large, which weight can't show.
    day = DayBuilder()
    day.add_vehicle(weight=100, volume=1.0)
    order = day.add_order(100, weight=1, volume=1.001)
    problem = day.build()

    solution = solve_and_assert_accepted(problem)

    assert drop_reasons(problem, solution) == {order: Capacity(1.0, 1.001, 100.0, 1.0)}


def test_given_a_day_cheapest_insertion_cannot_pack_when_solved_then_every_order_served() -> None:
    # {1, 4} and {2, 3} fit the two vehicles, but cheapest insertion filled the first with 1 + 2 and
    # stranded the 3 and 4 kg; a small day gets no CP-SAT rescue (ADR-184). Path cheapest arc packs
    # it.
    day = DayBuilder()
    day.add_vehicle(weight=5, volume=None)
    day.add_vehicle(weight=5, volume=None)
    for at, weight in ((100, 1), (200, 2), (300, 3), (400, 4)):
        day.add_order(at, weight=weight, volume=0)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == {0, 1, 2, 3}
    assert_accepted(problem, result.solution)


def test_given_each_dimension_tight_on_another_vehicle_when_solved_then_every_order_served() -> (
    None
):
    # A packing fits: the second vehicle takes the two 11 g orders, and the first the rest, 60 g and
    # 4 ml. Each capacity is a planted load plus the largest order (plus 1 ml of volume), room
    # enough in one dimension but not in two: cheapest insertion left one vehicle short on weight
    # and the other short on volume, so an order fit neither (ADR-184). Path cheapest arc packs it.
    day = DayBuilder()
    day.add_vehicle(weight=0.071, volume=0.007)
    day.add_vehicle(weight=0.033, volume=0.003)
    grams = (10, 10, 10, 10, 11, 10, 10, 11)
    millilitres = (2, 0, 0, 2, 0, 0, 0, 0)
    for at, weight, volume in zip((2, 1, 1, 2, 1, 1, 1, 1), grams, millilitres, strict=True):
        day.add_order(at, weight=weight / GRAMS_PER_KILOGRAM, volume=volume / MILLILITRES_PER_LITRE)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == set(range(len(grams)))
    assert_accepted(problem, result.solution)


def a_line_to_an_end_depot() -> DayBuilder:
    """A vehicle from the depot at 0 to an end depot at 1,000, which makes one direction best."""
    day = DayBuilder()
    end = day.add_depot(1_000)
    day.add_vehicle(end_depot=end)
    return day


def test_given_orders_on_a_line_to_the_end_depot_when_solved_then_the_stops_follow_the_line() -> (
    None
):
    # Catches a zero arc cost and swapped start and end nodes: added out of order, the orders are
    # served 100, 200, 300 on the way to 1,000.
    day = a_line_to_an_end_depot()
    third = day.add_order(300)
    first = day.add_order(100)
    second = day.add_order(200)
    problem = day.build()

    result = solve(problem)

    assert [route.stops for route in result.solution.routes] == [(first, second, third)]
    assert_accepted(problem, result.solution)


def test_given_no_road_between_two_orders_when_solved_then_the_route_avoids_that_pair() -> None:
    # With no road from 100 to 200, the best route goes 0, 200, 100, 1,000. Catches a no-road pair
    # priced at 0 and a transposed matrix, either of which would go 100 then 200.
    day = a_line_to_an_end_depot()
    near = day.add_order(100)
    far = day.add_order(200)
    day.remove_road(day.location_of(near), day.location_of(far))
    problem = day.build()

    # `BUDGET` searches past the first solution, which may drop `near` rather than reorder
    # (ADR-194).
    result = solve(problem)

    assert [route.stops for route in result.solution.routes] == [(far, near)]
    assert_accepted(problem, result.solution)


def test_given_the_reached_budget_when_solved_again_then_the_same_solution_and_reached() -> None:
    day = DayBuilder()
    day.add_vehicle(weight=3, volume=10)
    day.add_vehicle(weight=3, volume=10)
    for at in (100, 200, 300, 400):
        day.add_order(at)
    problem = day.build()

    first = solve(problem)
    replayed = OrToolsSolver().solve(problem, None, first.reached, SEED)

    assert replayed == first


def test_given_a_one_order_day_when_solved_past_its_first_solution_then_the_stall_ends_the_search() -> (  # noqa: E501 -- the case in full
    None
):
    # ADR-194: with the order droppable, guided local search never runs out of moves, so only the
    # stall limit ends this search; without it the test hangs. It also catches the budget handed
    # back as `reached`: one order has fewer than 100 solutions.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)
    problem = day.build()

    first = OrToolsSolver().solve(problem, None, SolutionLimit(100), SEED)
    replayed = OrToolsSolver().solve(problem, None, first.reached, SEED)

    assert isinstance(first.reached, SolutionLimit)
    assert first.reached.solutions < 100
    assert served(first.solution) == {0}
    assert_accepted(problem, first.solution)
    assert replayed == first


def test_given_a_one_order_day_and_an_hour_long_time_limit_when_solved_then_it_returns_at_the_stall() -> (  # noqa: E501 -- the case in full
    None
):
    # ADR-194 decision 2: the stall ends a timed search too. This test is on a clock, as the next
    # one is: it asserts nothing the clock decides, and without the stall it hangs.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)
    problem = day.build()

    timed = OrToolsSolver().solve(problem, None, TimeLimit(3_600), SEED)
    replayed = OrToolsSolver().solve(problem, None, timed.reached, SEED)

    assert_accepted(problem, timed.solution)
    assert replayed == timed


def test_given_a_time_limit_when_solved_then_reached_replays_the_same_solution() -> None:
    # On a clock (ADR-184): it asserts nothing the clock decides, only that the
    # solution is accepted and that its `reached` replays it. Catches a limit too short to find a
    # first solution, such as seconds read as milliseconds. A limit read too long only slows it, and
    # an ignored one runs until the stall ends it or, if none comes, until CI's job timeout.
    day = DayBuilder()
    day.add_vehicle(weight=3, volume=10)
    day.add_vehicle(weight=3, volume=10)
    for at in (100, 200, 300, 400):
        day.add_order(at)
    problem = day.build()

    timed = OrToolsSolver().solve(problem, None, TimeLimit(0.1), SEED)
    replayed = OrToolsSolver().solve(problem, None, timed.reached, SEED)

    assert_accepted(problem, timed.solution)
    assert replayed == timed


def test_given_two_depots_and_another_drivers_roster_when_solved_then_the_route_carries_them() -> (
    None
):
    day = DayBuilder()
    day.add_driver()
    rostered = day.add_driver()
    start = day.add_depot(-100)
    end = day.add_depot(300)
    vehicle = day.add_vehicle(start_depot=start, end_depot=end, driver=rostered)
    day.add_order(100)
    problem = day.build()

    result = solve(problem)

    [route] = result.solution.routes
    assert (route.vehicle, route.driver) == (vehicle, rostered)
    assert (route.start, route.end) == (day.depots[start].location, day.depots[end].location)
    assert_accepted(problem, result.solution)


def test_given_a_vehicle_whose_depot_has_no_location_when_solved_then_it_drives_no_route() -> None:
    day = DayBuilder()
    nowhere = day.add_depot(None)
    excluded = day.add_vehicle(start_depot=nowhere, end_depot=nowhere)
    day.add_vehicle()
    orders = {day.add_order(at) for at in (100, 200)}
    problem = day.build()

    result = solve(problem)

    assert excluded not in {route.vehicle for route in result.solution.routes}
    assert served(result.solution) == orders
    assert_accepted(problem, result.solution)


def test_given_no_usable_vehicle_when_solved_then_every_order_dropped_and_no_crash() -> None:
    # OR-Tools aborts the whole process on a model with no vehicle, so the solver never builds one.
    day = DayBuilder()
    nowhere = day.add_depot(None)
    day.add_vehicle(start_depot=nowhere, end_depot=nowhere)
    order = day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert result.solution.routes == ()
    assert result.solution.dropped == {order}
    assert result.reached == SolutionLimit(1)
    assert_accepted(problem, result.solution)


def test_given_an_unusable_vehicle_first_when_solved_then_the_usable_one_routes_on_its_own() -> (
    None
):
    # Catches capacities or depots read by the model's vehicle index instead of the problem's: the
    # unusable vehicle 0 is too small for the load, and its depot has no location.
    day = DayBuilder()
    nowhere = day.add_depot(None)
    day.add_vehicle(weight=1, start_depot=nowhere, end_depot=nowhere)
    end = day.add_depot(1_000)
    usable = day.add_vehicle(weight=100, end_depot=end)
    near = day.add_order(100, weight=10)
    far = day.add_order(200, weight=10)
    problem = day.build()

    result = solve(problem)

    [route] = result.solution.routes
    assert (route.vehicle, route.stops) == (usable, (near, far))
    assert (route.start, route.end) == (day.depots[0].location, day.depots[end].location)
    assert_accepted(problem, result.solution)


def test_given_an_unreachable_order_when_solved_then_it_is_dropped_and_the_rest_served() -> None:
    # It has a location but no road: only the exclusion keeps it out of the model.
    day = DayBuilder()
    day.add_vehicle()
    unreachable = day.add_order(100, reachable=False)
    reachable = day.add_order(200)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == {reachable}
    assert result.solution.dropped == {unreachable}
    assert_accepted(problem, result.solution)


def test_given_two_vehicles_and_one_order_when_solved_then_one_route() -> None:
    day = DayBuilder()
    day.add_vehicle()
    day.add_vehicle()
    order = day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert [route.stops for route in result.solution.routes] == [(order,)]


def test_given_no_order_when_solved_then_no_route() -> None:
    day = DayBuilder()
    day.add_vehicle()
    problem = day.build()

    result = solve(problem)

    assert result.solution.routes == ()
    assert_accepted(problem, result.solution)


def test_given_an_order_without_a_location_when_solved_then_the_rest_are_served() -> None:
    day = DayBuilder()
    day.add_vehicle()
    unlocated = day.add_order(None)
    routable = day.add_order(100)
    problem = day.build()

    result = solve(problem)

    assert served(result.solution) == {routable}
    # validate counts an excluded order as dropped either way, so only this catches it missing.
    assert result.solution.dropped == {unlocated}
    assert_accepted(problem, result.solution)


ROOM_PER_ORDER = 0.001


@st.composite
def days_that_fit(draw: st.DrawFn) -> Problem:
    """A day whose orders are packed into its vehicles before its one binding capacity is drawn.

    Each order is put on a drawn vehicle. One dimension, drawn, binds: each vehicle's capacity in it
    is its planted load plus the day's largest order and a drawn slack. The other can't bind: it has
    no limit, or the whole day's load. Then placing orders while they fit is enough to find a
    packing, which matters since the CP-SAT fallback is off (ADR-184): while an order is still
    unplaced, some vehicle carries less than its planted load in the binding dimension, so the room
    for the largest order takes it. With both dimensions near their loads that fails: one vehicle
    can be under its planted weight but over its planted volume, and another the other way round,
    so the order fits neither (ADR-184). Weights and volumes are whole grams and millilitres, which
    the integer model holds exactly.
    """
    day = DayBuilder(travel=draw(travel_models()))
    vehicle_count = draw(st.integers(min_value=1, max_value=4))
    loads = [[0.0, 0.0] for _ in range(vehicle_count)]
    largest = [0.0, 0.0]
    for _ in range(draw(st.integers(min_value=1, max_value=12))):
        weight = draw(st.integers(min_value=10, max_value=50_000)) / GRAMS_PER_KILOGRAM
        volume = draw(st.integers(min_value=0, max_value=50_000)) / MILLILITRES_PER_LITRE
        packed = loads[draw(st.integers(min_value=0, max_value=vehicle_count - 1))]
        packed[0] += weight
        packed[1] += volume
        largest = [max(largest[0], weight), max(largest[1], volume)]
        day.add_order(draw(points), weight=weight, volume=volume)
    weight_binds = draw(st.booleans())
    no_volume_limit = draw(st.booleans())
    whole_day = [sum(load[0] for load in loads), sum(load[1] for load in loads)]
    for weight_load, volume_load in loads:
        slack = draw(st.floats(min_value=0, max_value=20, allow_nan=False))
        volume_capacity: float | None
        if weight_binds:
            weight_capacity = weight_load + largest[0] + slack
            volume_capacity = None if no_volume_limit else whole_day[1] + ROOM_PER_ORDER
        else:
            weight_capacity = whole_day[0] + ROOM_PER_ORDER
            volume_capacity = volume_load + largest[1] + slack + ROOM_PER_ORDER
        day.add_vehicle(weight=weight_capacity, volume=volume_capacity)
    return day.build()


@PROPERTY_SETTINGS
@seed(PROPERTY_SEED)
@given(problem=days_that_fit())
def test_given_any_day_that_fits_when_solved_then_every_order_served_and_accepted(
    problem: Problem,
) -> None:
    result = OrToolsSolver().solve(problem, None, EVERY_ORDER_SERVED, SEED)

    assert served(result.solution) == set(range(len(problem.orders.exclusion)))
    assert_accepted(problem, result.solution)


TENTHS_PER_GRAM = 10
SHORT_OF_LOAD = 0.0005
EXACT, ROOMY, SHORT = "exact", "roomy", "short"
MARGINS = st.sampled_from([EXACT, ROOMY, SHORT])
WEIGHT, VOLUME, BOTH = "weight", "volume", "both"


@st.composite
def days_at_capacity(draw: st.DrawFn) -> tuple[Problem, bool]:
    """A day in decimal kilograms and litres whose capacities sit at or near a planted packing.

    Each order is put on a drawn vehicle. Then the dimensions that may bind are drawn: weight,
    volume, or both. In each that may bind, each vehicle's capacity is drawn apart: exactly its
    planted load, its load less half a gram or millilitre, or roomy. Drawn apart, a vehicle may be
    short on volume alone, which only the volume limit catches. A dimension that can't bind gets the
    whole day's load, and a gram or millilitre per order.

    A roomy capacity is the planted load plus the day's largest order, plus a gram or millilitre per
    planted order, which covers each demand's rounding up to its next whole unit. A day is roomy
    when one dimension binds and every vehicle is roomy in it. The room for the largest order is
    what a heuristic that places orders while they fit needs, since the CP-SAT fallback, which
    would search for a packing, is off (ADR-184): while an order is still unplaced, some vehicle
    carries less than its planted load in the binding dimension, so that room always takes it,
    wherever the other orders went. With both dimensions binding it doesn't hold, so such a day is
    never roomy (ADR-184); nor does a planted load alone, since such a heuristic can strand an order
    even when a packing fits. The days stay at six orders at most, which keeps the property quick.

    Returns:
        The day, and whether it is roomy.
    """
    day = DayBuilder(travel=draw(travel_models()))
    vehicle_count = draw(st.integers(min_value=1, max_value=3))
    loads = [[0.0, 0.0] for _ in range(vehicle_count)]
    planted = [0] * vehicle_count
    tenths_per_unit = GRAMS_PER_KILOGRAM * TENTHS_PER_GRAM
    for _ in range(draw(st.integers(min_value=1, max_value=6))):
        weight = draw(st.integers(min_value=1, max_value=500_000)) / tenths_per_unit
        volume = draw(st.integers(min_value=0, max_value=500_000)) / tenths_per_unit
        vehicle = draw(st.integers(min_value=0, max_value=vehicle_count - 1))
        loads[vehicle][0] += weight
        loads[vehicle][1] += volume
        planted[vehicle] += 1
        day.add_order(draw(points), weight=weight, volume=volume)
    largest_weight = max(day.orders, key=lambda order: order.weight_kg).weight_kg
    largest_volume = max(day.orders, key=lambda order: order.volume_l).volume_l
    whole_weight = sum(load[0] for load in loads) + ROOM_PER_ORDER * len(day.orders)
    whole_volume = sum(load[1] for load in loads) + ROOM_PER_ORDER * len(day.orders)
    binding = draw(st.sampled_from([WEIGHT, VOLUME, BOTH]))
    every_vehicle_roomy = binding != BOTH
    for (weight_load, volume_load), orders in zip(loads, planted, strict=True):
        weight_margin = draw(MARGINS) if binding != VOLUME else ROOMY
        volume_margin = draw(MARGINS) if binding != WEIGHT else ROOMY
        every_vehicle_roomy &= weight_margin == volume_margin == ROOMY
        day.add_vehicle(
            weight=(
                capacity_at(weight_load, orders, largest_weight, weight_margin)
                if binding != VOLUME
                else whole_weight
            ),
            volume=(
                capacity_at(volume_load, orders, largest_volume, volume_margin)
                if binding != WEIGHT
                else whole_volume
            ),
        )
    return day.build(), every_vehicle_roomy


def capacity_at(load: float, orders: int, largest: float, margin: str) -> float:
    """A capacity at a planted load, roomy over it, or half a gram or millilitre short of it."""
    if margin == ROOMY:
        return load + largest + ROOM_PER_ORDER * orders
    if margin == SHORT:
        return max(load - SHORT_OF_LOAD, 0.0)
    return load


@PROPERTY_SETTINGS
@seed(PROPERTY_SEED)
@given(drawn=days_at_capacity())
def test_given_any_day_at_capacity_when_solved_then_its_solution_is_accepted(
    drawn: tuple[Problem, bool],
) -> None:
    problem, every_vehicle_roomy = drawn

    result = OrToolsSolver().solve(problem, None, EVERY_ORDER_SERVED, SEED)

    if every_vehicle_roomy:
        assert served(result.solution) == set(range(len(problem.orders.exclusion)))
    assert_accepted(problem, result.solution)
