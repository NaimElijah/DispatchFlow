"""The ports the use cases call: the solver, its registry and the stopwatch (ADR-004, ADR-044).

Every solver implements `Solver`, and a solve picks one by name from the `SolverRegistry`, which
has no default (ADR-004). A `Budget` bounds the search: a time limit, an iteration budget or a
solution limit; the last two let a test run without the wall clock (NFR-82, NFR-175). A solver may
stop before the budget is used up (ADR-194). The `Stopwatch` times the search for the response's
stats, so the use cases read no clock of their own.

A request the service cannot run, because it names an unknown solver, or a budget its solver cannot
honour or too short to search in, raises `UnknownSolverError` or `UnsupportedBudgetError`, which
propagate out of the use case. A solver that could not return a solution raises
`SearchFailedError` with its `SearchFailure`, which the use case answers as `Failed` (ADR-004).
"""

from collections.abc import Sequence
from dataclasses import dataclass
from enum import StrEnum
from typing import Protocol

from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Solution


@dataclass(frozen=True, slots=True)
class TimeLimit:
    """A budget that ends the search after a number of seconds (ADR-044, BR-75).

    Attributes:
        seconds: How long the search may run, from its start, after the matrix is built. In a
            daily solve the judging of its solution runs inside a request's limit too, so the
            solver gets less (ADR-051).
    """

    seconds: float


@dataclass(frozen=True, slots=True)
class IterationLimit:
    """A budget that ends the search after a number of iterations (ADR-044, NFR-13, NFR-82).

    Attributes:
        iterations: How many iterations the search may make.
    """

    iterations: int


@dataclass(frozen=True, slots=True)
class SolutionLimit:
    """A budget that ends the search after a number of solutions found (ADR-044, NFR-82).

    Attributes:
        solutions: How many solutions the search may find.
    """

    solutions: int


type Budget = TimeLimit | IterationLimit | SolutionLimit
"""What bounds a search: a time limit, an iteration budget or a solution limit (ADR-044).

A solver may stop before the budget is used up (ADR-194)."""


class UnknownSolverError(LookupError):
    """A request names a solver the registry does not hold (ADR-004, FR-20).

    It is a refused request, not a failed search: it propagates out of the use case, and no other
    solver is tried in its place. The message names the solver, never the problem's contents.
    """


class UnsupportedBudgetError(ValueError):
    """A request gives a budget its solver cannot honour (ADR-044, ADR-051).

    Either its kind, such as an iteration limit for a solver that counts none, or its value, such as
    a time limit too short to leave any search time once the judging's allowance is kept. It is a
    refused request, not a failed search: it propagates out of the use case. The message names the
    solver and the budget, never the problem's contents.
    """


class SearchFailure(StrEnum):
    """Why a search returned no solution: the closed kind a `Failed` outcome carries (ADR-004).

    Each value is the code the contract sends for it, so the core maps the kind without reading
    the message.
    """

    SOLVER_FAILED = "SOLVER_FAILED"
    """The solver failed, in setting up its search or while it searched."""
    NO_SOLUTION_WITHIN_BUDGET = "NO_SOLUTION_WITHIN_BUDGET"
    """The solver found no solution before its budget ended the search."""


class SearchFailedError(Exception):
    """A solver's failure to return a solution, which the use case answers as `Failed` (ADR-004).

    The message names the solver, never the problem's contents.

    Attributes:
        kind: Why the search returned no solution.
    """

    def __init__(self, kind: SearchFailure, message: str) -> None:
        """Holds the failure's kind and message.

        Args:
            kind: Why the search returned no solution.
            message: What failed, naming the solver and never the problem's contents.
        """
        super().__init__(message)
        self.kind = kind


@dataclass(frozen=True, slots=True)
class SearchResult:
    """What a search returns: its routes, and how far it got (ADR-004, ADR-044).

    Attributes:
        solution: The routes and the dropped orders it proposes, not yet validated.
        reached: The budget that replays the search: the iterations or the solutions it reached,
            as an `IterationLimit` or a `SolutionLimit` of the kind the solver counts, so a
            time-limited result can be replayed under that budget (NFR-13, NFR-115).
    """

    solution: Solution
    reached: IterationLimit | SolutionLimit


class Solver(Protocol):
    """One solver behind the one port, chosen by name for each solve (ADR-004, ADR-044).

    Its own objective value is never reported: `Problem.cost` scores what it returns, and
    `Problem.validate` judges it (BR-09, BR-15, BR-42).
    """

    @property
    def name(self) -> str:
        """The name a request chooses it by, such as ``ortools`` (FR-20)."""

    @property
    def version(self) -> str:
        """Its version, which the stats report, as `GET /v1/solvers` will once it is built."""

    def solve(
        self, problem: Problem, start: Solution | None, budget: Budget, seed: int
    ) -> SearchResult:
        """Searches for routes within the budget (ADR-044), and may stop before it (ADR-194).

        Args:
            problem: The problem to solve, built by `ProblemFactory`.
            start: A warm start to search from, or None for a cold start (FR-273, FR-280).
            budget: What bounds the search.
            seed: The seed of every random choice, so a run can be replayed (NFR-13, ADR-005).

        Returns:
            The routes and the dropped orders it proposes, not yet validated, and the budget that
            replays the search: the iterations or the solutions it reached.

        Raises:
            UnsupportedBudgetError: If it cannot honour the budget's kind or value, before it
                searches.
            SearchFailedError: If it fails, or finds no solution within its budget, with the kind.
        """


class SolverRegistry:
    """The solvers the service holds, by name; it has no default (ADR-004)."""

    def __init__(self, solvers: Sequence[Solver]) -> None:
        """Holds the given solvers.

        Args:
            solvers: Every solver a request may choose, each under its own name.

        Raises:
            ValueError: If two solvers share a name, since a name must choose exactly one solver
                (ADR-004).
        """
        by_name: dict[str, Solver] = {}
        for solver in solvers:
            if solver.name in by_name:
                raise ValueError(f"two solvers are named {solver.name!r}")
            by_name[solver.name] = solver
        self._solvers = by_name

    def get(self, name: str) -> Solver:
        """The solver of that name (ADR-004, FR-20).

        Args:
            name: The solver's name, as the request gives it.

        Returns:
            The solver.

        Raises:
            UnknownSolverError: If the registry holds no solver of that name; it never falls back
                to another.
        """
        solver = self._solvers.get(name)
        if solver is None:
            raise UnknownSolverError(f"no solver is named {name!r}")
        return solver

    def names(self) -> tuple[str, ...]:
        """The names of the solvers held, in the order they were given (ADR-004).

        Returns:
            The names.
        """
        return tuple(self._solvers)


class Lap(Protocol):
    """A running measurement, started by a `Stopwatch`."""

    def elapsed(self) -> float:
        """The seconds since the lap started."""


class Stopwatch(Protocol):
    """Measures the search time for the stats; a test injects one it controls (NFR-175)."""

    def start(self) -> Lap:
        """Starts a lap.

        Returns:
            The lap, whose elapsed time runs from now.
        """
