"""The daily solve judges whatever its solver returns (BR-15, FR-18, ADR-004, ADR-044).

Fake solvers stand in for real ones, and a fake clock for the wall clock, so no test reads it
(NFR-175). Only the last test runs OR-Tools.
"""

import numpy as np
import pytest

from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.outcomes import Failed, Rejected, Solved, SolveStats
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SearchFailedError,
    SearchFailure,
    SolutionLimit,
    Solver,
    SolverRegistry,
    TimeLimit,
    UnknownSolverError,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.application.requests import DailyInputs, DailyRequest
from dispatchflow_optimizer.application.solve import Solve
from dispatchflow_optimizer.domain.errors import InvalidProblemError
from dispatchflow_optimizer.domain.exclusions import VehicleExclusion
from dispatchflow_optimizer.domain.rules import RuleId
from dispatchflow_optimizer.domain.solution import InvalidSolutionError
from dispatchflow_optimizer.domain.travel_time import TravelBucket, TravelTimeModel
from tests.application.fakes import (
    FAKE,
    REACHED,
    SEARCH_SECONDS,
    SEED,
    VERSION,
    FakeClock,
    FakeSolver,
    FakeStopwatch,
    raising,
    serving,
)
from tests.domain.builders import DEPOT_LOCATION, METRES_PER_SECOND, DayBuilder


def to_daily_inputs(day: DayBuilder) -> DailyInputs:
    durations = day.durations()
    return DailyInputs(
        orders=tuple(day.orders),
        depots=tuple(day.depots),
        vehicles=tuple(day.vehicles),
        drivers=tuple(day.drivers),
        durations=durations,
        distances=durations * METRES_PER_SECOND,
        travel=day.travel,
        day_length=day.day_length,
        fixed_vehicle_cost=day.fixed_vehicle_cost,
        door_window_rate=day.door_window_rate,
        breaks_reserved=day.breaks_reserved,
        departure_allowance=day.departure_allowance,
        removed_by_dispatcher=frozenset(day.removed_by_dispatcher),
    )


def run(
    day: DayBuilder, *solvers: Solver, solver: str = FAKE, budget: Budget = REACHED
) -> Solved | Rejected | Failed:
    """Runs the request on the given solvers; the stopwatch reads the first fake solver's clock."""
    clock = next((each.clock for each in solvers if isinstance(each, FakeSolver)), FakeClock())
    use_case = Solve(SolverRegistry(solvers), FakeStopwatch(clock))
    return use_case.run(
        DailyRequest(inputs=to_daily_inputs(day), solver=solver, budget=budget, seed=SEED)
    )


def fake_stats(budget: Budget, reached: IterationLimit | SolutionLimit | None) -> SolveStats:
    return SolveStats(
        solver=FAKE,
        version=VERSION,
        seed=SEED,
        budget=budget,
        search_seconds=SEARCH_SECONDS,
        reached=reached,
    )


def two_orders_one_without_a_location() -> DayBuilder:
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100)
    day.add_order(None)
    return day


def test_given_a_solver_whose_solution_is_feasible_when_run_then_solved_scored_and_every_drop_explained() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The order with no location is one the solver doesn't list, which the validator accepts
    # (BR-07), and the order at 200 is one it lists as dropped. Both need a reason (FR-144).
    day = DayBuilder()
    day.add_vehicle()
    served = day.add_order(100)
    unlisted = day.add_order(None)
    listed = day.add_order(200)
    answer = serving(served, dropped=frozenset({listed}))

    outcome = run(day, FakeSolver(answer))

    assert isinstance(outcome, Solved)
    problem = day.build()
    solution = answer(problem)
    expected = problem.validate(solution)
    assert outcome.solution == solution
    assert outcome.report.is_accepted
    assert [timing.returns_at for timing in outcome.report.timings] == [
        timing.returns_at for timing in expected.timings
    ]
    assert outcome.cost == problem.cost(solution, expected.timings)
    assert outcome.drop_reasons == {
        unlisted: problem.explain_drop(unlisted, solution),
        listed: problem.explain_drop(listed, solution),
    }
    assert outcome.excluded == {}
    assert outcome.stats == fake_stats(REACHED, REACHED)


def test_given_every_input_away_from_its_default_when_run_then_each_reaches_the_problem() -> None:
    day = DayBuilder(
        travel=TravelTimeModel(
            buckets=(TravelBucket(25_200, 34_200, 1.3),), off_peak_factor=1.0, buffer=0.1
        ),
        day_length=90_000,
        fixed_vehicle_cost=600,
        door_window_rate=2.5,
        breaks_reserved=True,
        removed_by_dispatcher={1},
        departure_allowance=900,
    )
    day.add_vehicle()
    day.add_order(100)
    day.add_order(200)
    solver = FakeSolver(serving(0, 1))

    run(day, solver)

    [received] = solver.problems
    expected = day.build()
    np.testing.assert_array_equal(received.durations, expected.durations)
    np.testing.assert_array_equal(received.distances, expected.distances)
    assert received.travel == expected.travel
    assert received.day_length == expected.day_length
    assert received.penalties == expected.penalties
    assert received.breaks_reserved == expected.breaks_reserved
    assert received.removed_by_dispatcher == expected.removed_by_dispatcher
    assert received.departure_allowance == expected.departure_allowance == 900


def test_given_a_fake_infeasible_solver_when_run_then_rejected_with_every_violation() -> None:
    # NFR-170: the first order closes at 50 and is 100 s away, and the second is neither served nor
    # dropped, so two rules break.
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100, window=(0, 50))
    day.add_order(200)

    outcome = run(day, FakeSolver(serving(0)))

    assert isinstance(outcome, Rejected)
    assert not outcome.report.is_accepted
    assert {violation.rule for violation in outcome.report.violations} == {
        RuleId.BR_03,
        RuleId.BR_07,
    }
    assert outcome.stats == fake_stats(REACHED, REACHED)


@pytest.mark.parametrize("kind", list(SearchFailure))
def test_given_a_solver_that_fails_when_run_then_failed_with_its_kind(kind: SearchFailure) -> None:
    # No other solver is tried in its place (ADR-004), though the registry holds one that works.
    day = two_orders_one_without_a_location()
    other = FakeSolver(serving(0), name="other")

    outcome = run(day, FakeSolver(raising(SearchFailedError(kind, "fake failed"))), other)

    assert outcome == Failed(kind=kind, error="fake failed", stats=fake_stats(REACHED, None))
    assert other.budgets == []


def test_given_an_unknown_solver_name_when_run_then_unknown_solver_error() -> None:
    day = two_orders_one_without_a_location()

    with pytest.raises(UnknownSolverError, match="nobody"):
        run(day, FakeSolver(serving(0)), solver="nobody")


def test_given_a_budget_the_solver_cannot_honour_when_run_then_unsupported_budget_error() -> None:
    day = two_orders_one_without_a_location()
    refusal = UnsupportedBudgetError("fake cannot count iterations")

    with pytest.raises(UnsupportedBudgetError, match="fake cannot count iterations"):
        run(day, FakeSolver(raising(refusal)), budget=IterationLimit(10))


def test_given_a_solution_with_an_index_past_the_problem_when_run_then_invalid_solution_error() -> (
    None
):
    day = two_orders_one_without_a_location()

    with pytest.raises(InvalidSolutionError):
        run(day, FakeSolver(serving(99)))


def test_given_a_malformed_input_when_run_then_invalid_problem_error_before_any_search() -> None:
    day = DayBuilder()
    day.add_vehicle()
    day.add_order(100, weight=-1)
    solver = FakeSolver(serving(0))

    with pytest.raises(InvalidProblemError):
        run(day, solver)

    assert solver.budgets == []


def test_given_a_solver_that_raises_an_unexpected_error_when_run_then_it_propagates() -> None:
    # Only a SearchFailedError is a failed search; an unexpected error is a bug, and propagates.
    day = two_orders_one_without_a_location()
    other = FakeSolver(serving(0), name="other")

    with pytest.raises(RuntimeError, match="bug"):
        run(day, FakeSolver(raising(RuntimeError("bug"))), other)

    assert other.budgets == []


def test_given_a_vehicle_whose_depot_has_no_location_when_run_then_excluded_names_it() -> None:
    # FR-197, both of a daily solve's exclusions: the second vehicle's depot has no coordinates,
    # and the third has no road from its start depot to its end depot.
    day = two_orders_one_without_a_location()
    nowhere = day.add_depot(None)
    stranded = day.add_vehicle(start_depot=nowhere, end_depot=nowhere)
    far = day.add_depot(500)
    cut_off = day.add_vehicle(end_depot=far)
    far_location = day.depots[far].location
    assert far_location is not None
    day.remove_road(DEPOT_LOCATION, far_location)

    outcome = run(day, FakeSolver(serving(0, dropped=frozenset({1}))))

    assert isinstance(outcome, Solved)
    assert outcome.excluded == {
        stranded: VehicleExclusion.DEPOT_WITHOUT_LOCATION,
        cut_off: VehicleExclusion.NO_ROAD_BETWEEN_DEPOTS,
    }


def test_given_a_time_limit_when_run_then_the_solver_gets_the_limit_less_the_allowance() -> None:
    # ADR-051, TS §7.2: the judging runs inside the limit, and the stats give the request's limit.
    day = two_orders_one_without_a_location()
    solver = FakeSolver(serving(0, dropped=frozenset({1})))

    outcome = run(day, solver, budget=TimeLimit(10))

    assert isinstance(outcome, Solved)
    assert solver.budgets == [TimeLimit(9.5)]
    assert outcome.stats.budget == TimeLimit(10)


@pytest.mark.parametrize("budget", [IterationLimit(10), SolutionLimit(100)])
def test_given_a_budget_that_is_not_a_time_limit_when_run_then_the_solver_gets_it_unchanged(
    budget: Budget,
) -> None:
    day = two_orders_one_without_a_location()
    solver = FakeSolver(serving(0, dropped=frozenset({1})))

    outcome = run(day, solver, budget=budget)

    assert solver.budgets == [budget]
    assert outcome.stats.budget == budget


@pytest.mark.parametrize("limit", [0.5, 0.25])
def test_given_a_time_limit_no_longer_than_the_allowance_when_run_then_unsupported_budget_error(
    limit: float,
) -> None:
    # Nothing would be left for the search, so the request is refused before it starts.
    day = two_orders_one_without_a_location()
    solver = FakeSolver(serving(0, dropped=frozenset({1})))

    with pytest.raises(UnsupportedBudgetError, match=f"{FAKE}.*validation"):
        run(day, solver, budget=TimeLimit(limit))

    assert solver.budgets == []


def test_given_a_controlled_stopwatch_when_run_then_the_stats_carry_its_seconds_and_the_reached_budget() -> (  # noqa: E501 -- a Given/When/Then name past the line
    None
):
    # The fake search moves the clock 3 s, and reading the solver's version 100 s: the stats give
    # the search alone.
    day = two_orders_one_without_a_location()

    outcome = run(day, FakeSolver(serving(0, dropped=frozenset({1}))), budget=SolutionLimit(100))

    assert outcome.stats == fake_stats(SolutionLimit(100), REACHED)


def test_given_the_ortools_solver_and_a_solution_budget_when_run_then_solved() -> None:
    day = DayBuilder()
    day.add_vehicle()
    day.add_vehicle()
    for at in (100, 200, -150):
        day.add_order(at)

    outcome = run(day, OrToolsSolver(), solver="ortools", budget=SolutionLimit(1))

    assert isinstance(outcome, Solved)
    assert outcome.report.is_accepted
    assert {stop for route in outcome.solution.routes for stop in route.stops} == {0, 1, 2}
    assert outcome.drop_reasons == {}
    assert outcome.stats.solver == "ortools"
    assert outcome.stats.reached == SolutionLimit(1)
