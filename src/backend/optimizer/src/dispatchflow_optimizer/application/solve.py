"""The daily solve: builds the date's problem, runs the chosen solver, and judges what it returns.

The worker process that runs it, its lane and the kill past its deadline live in the adapter
(ADR-051, ADR-199, BR-32), so this use case is a plain function of its request.
"""

from typing import Final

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
    SearchFailedError,
    SolutionLimit,
    SolverRegistry,
    Stopwatch,
    TimeLimit,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.application.requests import DailyRequest
from dispatchflow_optimizer.domain.factory import ProblemFactory

VALIDATION_ALLOWANCE_SECONDS: Final = 0.5
"""The part of a time limit kept for what runs outside the search, so the solve stays inside the
limit (ADR-051, TS §7.2).

It covers the judging, `validate`, `cost` and every `explain_drop`, and the time a solver spends
outside its own limit: OR-Tools builds its model before its limit starts. Measured on 2026-12-11 on
a developer's Windows laptop, on 200 orders and 15 vehicles:

- the judging took 4 ms at most with every order served, and 293 ms at most with every order
  dropped, the worst case, since each drop is explained;
- OR-Tools ran past its limit by 0.09 to 0.19 s.

Together that is up to about 0.48 s, so 0.5 s leaves about 0.02 s on a quiet machine, and a busy
one can pass the limit. It must stay under 1 second, the contract's smallest time limit, or
`Solve` would refuse a request the contract allows. Timing the whole `Solve.run` on the realistic
day is still open (#190).
"""


class Solve:
    """Solves a date's orders with the solver the request names (FR-18, FR-20, ADR-044)."""

    def __init__(self, solvers: SolverRegistry, stopwatch: Stopwatch) -> None:
        """Holds the ports the solve uses.

        Args:
            solvers: The service's registry, which holds only FR-20's solvers: OR-Tools, and the
                DispatchFlow solver once it is built. The baseline's is never in it (FR-39).
            stopwatch: Times the search for the stats.
        """
        self._solvers = solvers
        self._stopwatch = stopwatch

    def run(self, request: DailyRequest) -> SolveOutcome:
        """Builds the problem with `ProblemFactory.daily`, solves it cold, and judges the result.

        The solver searches from no warm start under the request's budget and seed. Its solution
        is judged by `Problem.validate`, never by the solver itself. An accepted one is scored by
        `Problem.cost`, and each unserved order gets its reason from `Problem.explain_drop` (BR-09,
        BR-15, BR-42, FR-144). The validator runs inside the request's limit (ADR-051, TS §7.2).
        The solver's `SearchResult.reached` goes into the stats (NFR-13), and the problem's
        vehicle exclusions into `Solved.excluded` (FR-197).

        It catches the `SearchFailedError` the solver raises, failing or finding no solution
        within its budget, and answers `Failed` with its kind; no other solver is tried in its
        place (ADR-004).

        A time limit reaches the solver less `VALIDATION_ALLOWANCE_SECONDS`; a solution or
        iteration limit reaches it unchanged. The stats carry the request's budget as it was sent,
        and time the search alone.

        Args:
            request: The date's inputs, and the solver, budget and seed.

        Returns:
            The validated, scored solution with its drop reasons and excluded vehicles, the
            validator's refusal, or the solver's failure.

        Raises:
            InvalidProblemError: If an input is malformed or contradicts another.
            InvalidSolutionError: If the solver returns a solution of the wrong shape.
            UnknownSolverError: If the registry holds no solver of that name, which is a refused
                request, not a failed search (ADR-004).
            UnsupportedBudgetError: If the solver cannot honour the budget's kind or value, which is
                a refused request too (ADR-044), or a time limit is no longer than
                `VALIDATION_ALLOWANCE_SECONDS`, which leaves the search no time.
        """
        inputs = request.inputs
        problem = ProblemFactory.daily(
            orders=inputs.orders,
            depots=inputs.depots,
            vehicles=inputs.vehicles,
            drivers=inputs.drivers,
            durations=inputs.durations,
            distances=inputs.distances,
            travel=inputs.travel,
            day_length=inputs.day_length,
            fixed_vehicle_cost=inputs.fixed_vehicle_cost,
            door_window_rate=inputs.door_window_rate,
            breaks_reserved=inputs.breaks_reserved,
            departure_allowance=inputs.departure_allowance,
            removed_by_dispatcher=inputs.removed_by_dispatcher,
        )
        solver = self._solvers.get(request.solver)
        budget = _search_budget(request.budget, solver.name)

        def build_stats(
            search_seconds: float, reached: IterationLimit | SolutionLimit | None
        ) -> SolveStats:
            return SolveStats(
                solver=solver.name,
                version=solver.version,
                seed=request.seed,
                budget=request.budget,
                search_seconds=search_seconds,
                reached=reached,
            )

        # The lap is read before `build_stats` runs, so the solver's version lookup isn't timed.
        lap = self._stopwatch.start()
        try:
            result = solver.solve(problem, None, budget, request.seed)
        except SearchFailedError as error:
            return Failed(kind=error.kind, error=str(error), stats=build_stats(lap.elapsed(), None))
        searched = build_stats(lap.elapsed(), result.reached)
        report = problem.validate(result.solution)
        if not report.is_accepted:
            return Rejected(report=report, stats=searched)
        return Solved(
            solution=result.solution,
            report=report,
            cost=problem.cost(result.solution, report.timings),
            drop_reasons={
                order: problem.explain_drop(order, result.solution)
                for order in problem.unserved(result.solution)
            },
            excluded={
                vehicle: exclusion
                for vehicle, exclusion in enumerate(problem.vehicles.exclusion)
                if exclusion is not None
            },
            stats=searched,
        )


def _search_budget(budget: Budget, solver: str) -> Budget:
    """The budget the solver gets: a time limit less the validation allowance, else unchanged."""
    if not isinstance(budget, TimeLimit):
        return budget
    if budget.seconds <= VALIDATION_ALLOWANCE_SECONDS:
        raise UnsupportedBudgetError(
            f"{solver} gets no time to search in a time limit of {budget.seconds} s, after the "
            f"{VALIDATION_ALLOWANCE_SECONDS} s kept for validation"
        )
    return TimeLimit(budget.seconds - VALIDATION_ALLOWANCE_SECONDS)
