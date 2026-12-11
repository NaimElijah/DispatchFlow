"""The daily solve judges whatever its solver returns (BR-15, FR-18, ADR-004, ADR-044).

Fake solvers stand in for real ones, and a fake stopwatch for the clock, so no test reads the wall
clock (NFR-175). Only the last test runs OR-Tools.
"""

from collections.abc import Callable
from dataclasses import dataclass, field

import pytest

from dispatchflow_optimizer.adapters.outbound.solvers.ortools.solver import OrToolsSolver
from dispatchflow_optimizer.application.outcomes import Failed, Rejected, Solved
from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
    Solver,
    SolverRegistry,
    TimeLimit,
    UnknownSolverError,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.application.requests import DailyInputs, DailyRequest
from dispatchflow_optimizer.application.solve import VALIDATION_ALLOWANCE_SECONDS, Solve
from dispatchflow_optimizer.domain.exclusions import VehicleExclusion
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.rules import RuleId
from dispatchflow_optimizer.domain.solution import InvalidSolutionError, Route, Solution
from tests.domain.builders import METRES_PER_SECOND, DayBuilder

FAKE: str = "fake"
VERSION = "1.0"
SEED = 7
REACHED = SolutionLimit(37)
LAP_SECONDS = 2.5


@dataclass
class FakeLap:
    seconds: float

    def elapsed(self) -> float:
        return self.seconds


@dataclass
class FakeStopwatch:
    seconds: float = LAP_SECONDS

    def start(self) -> FakeLap:
        return FakeLap(self.seconds)


@dataclass
class FakeSolver:
    """A solver whose answer a test chooses; it records the budget it was given."""

    answer: Callable[[Problem], Solution]
    name: str = FAKE
    version: str = VERSION
    budgets: list[Budget] = field(default_factory=list)

    def solve(
        self, problem: Problem, start: Solution | None, budget: Budget, seed: int
    ) -> SearchResult:
        assert start is None
        assert seed == SEED
        self.budgets.append(budget)
        return SearchResult(self.answer(problem), REACHED)


def raising(error: Exception) -> Callable[[Problem], Solution]:
    def answer(problem: Problem) -> Solution:
        raise error

    return answer


def serving(*stops: int, dropped: frozenset[int] = frozenset()) -> Callable[[Problem], Solution]:
    """One route on vehicle 0, through the given orders, with the given orders dropped."""

    def answer(problem: Problem) -> Solution:
        route = Route(
            vehicle=0,
            driver=int(problem.vehicles.driver[0]),
            start=int(problem.vehicles.start_location[0]),
            end=int(problem.vehicles.end_location[0]),
            stops=stops,
        )
        return Solution(routes=(route,), dropped=dropped)

    return answer


def inputs(day: DayBuilder) -> DailyInputs:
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
        removed_by_dispatcher=frozenset(day.removed_by_dispatcher),
    )


def run(
    day: DayBuilder,
    *solvers: Solver,
    solver: str = FAKE,
    budget: Budget = REACHED,
    stopwatch: FakeStopwatch | None = None,
) -> Solved | Rejected | Failed:
    use_case = Solve(SolverRegistry(solvers), stopwatch or FakeStopwatch())
    return use_case.run(DailyRequest(inputs=inputs(day), solver=solver, budget=budget, seed=SEED))


def two_orders_one_without_a_location() -> DayBuilder:
    day = DayBuilder()
    day.vehicle()
    day.order(100)
    day.order(None)
    return day


def test_given_a_solver_whose_solution_is_feasible_when_run_then_solved_scored_and_every_drop_explained() -> (  # noqa: E501 -- the name is #167's
    None
):
    day = two_orders_one_without_a_location()
    answer = serving(0, dropped=frozenset({1}))

    outcome = run(day, FakeSolver(answer))

    assert isinstance(outcome, Solved)
    problem = day.build()
    expected = problem.validate(answer(problem))
    assert outcome.solution == answer(problem)
    assert outcome.report.accepted
    assert outcome.cost == problem.cost(answer(problem), expected.timings)
    assert outcome.drop_reasons == {1: problem.explain_drop(1, answer(problem))}
    assert outcome.excluded == {}


def test_given_a_fake_infeasible_solver_when_run_then_rejected_with_every_violation() -> None:
    # NFR-170: the first order closes at 50 and is 100 s away, and the second is neither served nor
    # dropped, so two rules break.
    day = DayBuilder()
    day.vehicle()
    day.order(100, window=(0, 50))
    day.order(200)

    outcome = run(day, FakeSolver(serving(0)))

    assert isinstance(outcome, Rejected)
    assert not outcome.report.accepted
    assert {violation.rule for violation in outcome.report.violations} == {
        RuleId.BR_03,
        RuleId.BR_07,
    }
    assert outcome.stats.reached == REACHED


@pytest.mark.parametrize("kind", list(SearchFailure))
def test_given_a_solver_that_fails_when_run_then_failed_with_its_kind(kind: SearchFailure) -> None:
    day = two_orders_one_without_a_location()

    outcome = run(day, FakeSolver(raising(SearchFailedError(kind, "fake failed"))))

    assert isinstance(outcome, Failed)
    assert outcome.kind is kind
    assert outcome.error == "fake failed"
    assert outcome.stats.reached is None
    assert outcome.stats.search_seconds == LAP_SECONDS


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


def test_given_a_vehicle_whose_depot_has_no_location_when_run_then_excluded_names_it() -> None:
    # FR-197: the second vehicle starts and ends at a depot with no coordinates.
    day = two_orders_one_without_a_location()
    nowhere = day.depot(None)
    stranded = day.vehicle(start_depot=nowhere, end_depot=nowhere)

    outcome = run(day, FakeSolver(serving(0, dropped=frozenset({1}))))

    assert isinstance(outcome, Solved)
    assert outcome.excluded == {stranded: VehicleExclusion.DEPOT_WITHOUT_LOCATION}


def test_given_a_time_limit_when_run_then_the_solver_gets_the_limit_less_the_allowance() -> None:
    # ADR-051, NFR-119: validation runs inside the limit.
    day = two_orders_one_without_a_location()
    solver = FakeSolver(serving(0, dropped=frozenset({1})))
    limit = VALIDATION_ALLOWANCE_SECONDS + 10

    outcome = run(day, solver, budget=TimeLimit(limit))

    assert isinstance(outcome, Solved)
    assert solver.budgets == [TimeLimit(limit - VALIDATION_ALLOWANCE_SECONDS)]
    assert outcome.stats.budget == TimeLimit(limit - VALIDATION_ALLOWANCE_SECONDS)


@pytest.mark.parametrize("limit", [VALIDATION_ALLOWANCE_SECONDS, VALIDATION_ALLOWANCE_SECONDS / 2])
def test_given_a_time_limit_no_longer_than_the_allowance_when_run_then_unsupported_budget_error(
    limit: float,
) -> None:
    # Nothing would be left for the search, so the request is refused before it starts.
    day = two_orders_one_without_a_location()
    solver = FakeSolver(serving(0, dropped=frozenset({1})))

    with pytest.raises(UnsupportedBudgetError, match="validation"):
        run(day, solver, budget=TimeLimit(limit))

    assert solver.budgets == []


def test_given_a_controlled_stopwatch_when_run_then_the_stats_carry_its_seconds_and_the_reached_budget() -> (  # noqa: E501 -- the name is #167's
    None
):
    day = two_orders_one_without_a_location()

    outcome = run(
        day,
        FakeSolver(serving(0, dropped=frozenset({1}))),
        budget=SolutionLimit(100),
        stopwatch=FakeStopwatch(seconds=4.25),
    )

    assert isinstance(outcome, Solved)
    assert outcome.stats.solver == FAKE
    assert outcome.stats.version == VERSION
    assert outcome.stats.seed == SEED
    assert outcome.stats.budget == SolutionLimit(100)
    assert outcome.stats.search_seconds == 4.25
    assert outcome.stats.reached == REACHED


def test_given_the_ortools_solver_and_a_solution_budget_when_run_then_solved() -> None:
    day = DayBuilder()
    day.vehicle()
    day.vehicle()
    for at in (100, 200, -150):
        day.order(at)

    outcome = run(day, OrToolsSolver(), solver="ortools", budget=SolutionLimit(1))

    assert isinstance(outcome, Solved)
    assert outcome.report.accepted
    assert {stop for route in outcome.solution.routes for stop in route.stops} == {0, 1, 2}
    assert outcome.drop_reasons == {}
    assert outcome.stats.solver == "ortools"
    assert outcome.stats.reached == SolutionLimit(1)
