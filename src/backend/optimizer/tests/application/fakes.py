"""Fakes for the application's ports: a clock and stopwatch a test controls, and a solver.

The fake solver moves the fake clock while it searches and while its version is read, so a test
can tell what a lap covered (NFR-175).
"""

from collections.abc import Callable
from dataclasses import dataclass, field
from typing import Final

from dispatchflow_optimizer.application.ports import Budget, SearchResult, SolutionLimit
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution

FAKE: Final = "fake"
VERSION: Final = "1.0"
SEED: Final = 7
REACHED: Final = SolutionLimit(37)
SEARCH_SECONDS: Final = 3.0
VERSION_LOOKUP_SECONDS: Final = 100.0
"""Far longer than a search, so a lap that covers the version lookup is plain to see."""


@dataclass
class FakeClock:
    now: float = 0.0


@dataclass
class FakeLap:
    clock: FakeClock
    started: float

    def elapsed(self) -> float:
        return self.clock.now - self.started


@dataclass
class FakeStopwatch:
    clock: FakeClock

    def start(self) -> FakeLap:
        return FakeLap(self.clock, self.clock.now)


@dataclass
class FakeSolver:
    """A solver whose answer a test chooses; it records each problem and budget it was given."""

    answer: Callable[[Problem], Solution]
    name: str = FAKE
    clock: FakeClock = field(default_factory=FakeClock)
    budgets: list[Budget] = field(default_factory=list)
    problems: list[Problem] = field(default_factory=list)

    @property
    def version(self) -> str:
        self.clock.now += VERSION_LOOKUP_SECONDS
        return VERSION

    def solve(
        self, problem: Problem, start: Solution | None, budget: Budget, seed: int
    ) -> SearchResult:
        assert start is None
        assert seed == SEED
        self.budgets.append(budget)
        self.problems.append(problem)
        self.clock.now += SEARCH_SECONDS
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
