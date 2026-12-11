"""The OR-Tools solver: the product's solver behind the `Solver` port (ADR-005, FR-17).

It routes a daily problem's orders within each vehicle's weight and volume capacity (BR-05). Time
is not modelled yet: windows, shifts and depot hours come with the time dimension, and pins are not
modelled either, so the validator may reject a route that breaks a time rule or a pin. A pair with
no road is only priced, not forbidden, so a route over one can come back and the validator then
refuses it with BR-14: for example, an order that only a vehicle too small for it can reach. The
time dimension will forbid such a pair. The fixed cost per vehicle used (FR-21) is not modelled
either, so the search doesn't try to use fewer vehicles.
"""

import importlib.metadata
import math
from typing import Final

from ortools.constraint_solver import pywrapcp, routing_enums_pb2

from dispatchflow_optimizer.application.ports import (
    Budget,
    IterationLimit,
    SearchFailedError,
    SearchFailure,
    SearchResult,
    SolutionLimit,
    TimeLimit,
    UnsupportedBudgetError,
)
from dispatchflow_optimizer.domain.indices import in_int64
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution
from dispatchflow_optimizer.domain.travel_time import CEILING_SLACK

NAME: Final = "ortools"

NO_ROAD_SECONDS: Final = 100_000
"""The arc cost of a pair with no road: above the longest date, 25 hours (ADR-088), so the time
dimension can forbid the pair once it exists."""

GRAMS_PER_KILOGRAM: Final = 1_000
MILLILITRES_PER_LITRE: Final = 1_000

LOAD_SLACK: Final = 1e-6
"""How far a load may sit off a whole gram or millilitre and still round to it, in grams or
millilitres.

It absorbs only the binary representation error of a decimal value. A demand of 0.1 + 0.2 kg is
300.00000000000006 g and rounds up to 300, not 301; a capacity of 1.001 kg is 1000.9999999999999 g
and rounds down to 1,001, not 1,000. It is a thousandth of `LIMIT_TOLERANCE`, which is in kilograms
and litres, so even a thousand demands rounded down never add up to a load the validator refuses. A
capacity gets no more than this: the validator's tolerance added before flooring could lift it to
the next whole gram, and the search would then pack a load the validator refuses as BR-05.
"""

MILLISECONDS_PER_SECOND: Final = 1_000

INT64_MAX_SECONDS: Final = (2**63 - 1) / MILLISECONDS_PER_SECOND
"""The longest time limit whose milliseconds OR-Tools can hold, checked before multiplying."""

NO_CP_SAT_FALLBACK: Final = 0
"""OR-Tools' node count below which a day the first heuristic can't solve goes to CP-SAT: none.

With its default of 20, only small days get the rescue, so tests would take a path a real day never
takes. CP-SAT also counts as one solution however long it runs, so `reached` couldn't replay a time
limit, and on loads that don't pack it searches for seconds to prove it (ADR-184).
"""

NO_SLACK_BETWEEN_STOPS: Final = 0
"""A capacity dimension's slack: a vehicle neither picks up nor sheds load between stops."""

START_EMPTY: Final = True
"""Each vehicle leaves its depot carrying nothing: a capacity dimension's cumul starts at zero."""


class OrToolsSolver:
    """Routes the orders with OR-Tools' routing library, within each vehicle's capacity.

    The model has one node per routable order and a start and an end node per usable vehicle. Its
    arc cost is the search's upper bound on travel (FR-322, ADR-048), in whole seconds, and its two
    capacity dimensions are in grams and millilitres, since OR-Tools takes integers. Demands are
    rounded up and capacities down, so OR-Tools never accepts a load the validator refuses. Every
    routable order must be served: a day whose load the fleet cannot carry has no solution.

    The search is guided local search on one thread (TS §7), with OR-Tools' CP-SAT fallback off
    (`NO_CP_SAT_FALLBACK`). The routing search takes no seed and draws no randomness, and CP-SAT's
    seed belongs to the fallback, so the same problem and solution limit give the same routes; a
    time limit reaches a different number of solutions on each run. The seed is accepted, as the
    port requires, and not read.

    Three limits follow from the model:

    - A day whose loads the first heuristic can't pack has no solution, even when a packing exists,
      until drops arrive (#176). It fails at once, whatever its size.
    - Guided local search may never reach a solution limit. On a hard day, where few moves lead
      anywhere, it runs until the process is stopped. The core sends a time limit; tests, the
      regression gate and studies send a solution limit, on days the search finishes, and so may a
      contract call, which the worker's backstop bounds (ADR-184).
    - Rounding demands up costs up to a gram or a millilitre per order, so a load within that of a
      capacity, which the validator accepts, may be refused.
    """

    @property
    def name(self) -> str:
        """The name a request chooses it by: ``ortools`` (FR-20)."""
        return NAME

    @property
    def version(self) -> str:
        """The installed OR-Tools version, which the pin in `pyproject.toml` fixes."""
        return importlib.metadata.version("ortools")

    def solve(
        self, problem: Problem, start: Solution | None, budget: Budget, seed: int
    ) -> SearchResult:
        """Searches for routes that serve every routable order until the budget ends the search.

        Args:
            problem: A daily problem, built by `ProblemFactory.daily`. A re-optimization's problem
                is refused: To Be Implemented. Its locked stops and start times aren't modelled
                yet.
            start: Must be None. A warm start from the current routes (FR-280) is refused: To Be
                Implemented.
            budget: A time limit or a solution limit.
            seed: Not read, since the search draws no randomness (ADR-005).

        Returns:
            One route per vehicle that serves an order, and the orders kept out of the search as
            dropped. `reached` is the number of solutions found, which replays the search.

        Raises:
            NotImplementedError: "To Be Implemented." (ADR-132) for a warm start or a
                re-optimization's problem.
            UnsupportedBudgetError: If the budget is an iteration limit, which OR-Tools cannot
                count, or a limit that isn't finite, positive and within int64.
            SearchFailedError: `NO_SOLUTION_WITHIN_BUDGET` if no solution serves every order,
                `SOLVER_FAILED` if OR-Tools fails or a value of the problem doesn't fit in its
                integers. Only research inputs reach the last (FR-390): the contract bounds what
                the core sends.
        """
        if start is not None or problem.reoptimization is not None:
            raise NotImplementedError("To Be Implemented.")
        if isinstance(budget, IterationLimit):
            raise UnsupportedBudgetError(
                f"{NAME} cannot count iterations; give a time limit or a solution limit"
            )
        _require_usable_limit(budget)
        every_order = range(len(problem.orders))
        routable_orders = tuple(order for order in every_order if problem.orders.is_routable(order))
        excluded = frozenset(every_order) - frozenset(routable_orders)
        usable_vehicles = problem.vehicles.usable()
        if not usable_vehicles:
            # OR-Tools aborts the whole process on a model with no vehicle, so none is built. Every
            # order is dropped, and the drop explainer names it NO_VEHICLE_AVAILABLE (FR-223). The
            # one empty solution is the one found.
            return SearchResult(
                Solution(routes=(), dropped=frozenset(every_order)), SolutionLimit(1)
            )
        try:
            model = _Model(problem, routable_orders, usable_vehicles)
        except OverflowError as error:
            raise SearchFailedError(
                SearchFailure.SOLVER_FAILED, f"{NAME} cannot hold a value of the problem in int64"
            ) from error
        return model.search(budget, excluded)


def _require_usable_limit(budget: TimeLimit | SolutionLimit) -> None:
    """Refuses a limit that isn't finite and positive or doesn't fit in int64.

    OR-Tools would reject such a limit, misread it as no solution, or fail to convert it. A time
    limit's seconds are compared before they are multiplied, which would overflow to inf.
    """
    if isinstance(budget, TimeLimit):
        seconds = budget.seconds
        fits = (
            math.isfinite(seconds)
            and 0 < seconds <= INT64_MAX_SECONDS
            and in_int64(math.ceil(seconds * MILLISECONDS_PER_SECOND))
        )
    else:
        fits = budget.solutions >= 1 and in_int64(budget.solutions)
    if not fits:
        raise UnsupportedBudgetError(
            f"{NAME} takes a {type(budget).__name__} only if it is finite, positive and fits in "
            "int64"
        )


class _Model:
    """One solve's routing model: its nodes, arc costs and capacity dimensions."""

    def __init__(
        self, problem: Problem, routable_orders: tuple[int, ...], usable_vehicles: tuple[int, ...]
    ) -> None:
        self._problem = problem
        self._routable_orders = routable_orders
        self._usable_vehicles = usable_vehicles
        # Nodes: the routable orders, then each vehicle's start and end.
        locations = [int(problem.orders.location[order]) for order in routable_orders]
        starts: list[int] = []
        ends: list[int] = []
        for vehicle in usable_vehicles:
            starts.append(len(locations))
            locations.append(int(problem.vehicles.start_location[vehicle]))
            ends.append(len(locations))
            locations.append(int(problem.vehicles.end_location[vehicle]))
        self._manager = pywrapcp.RoutingIndexManager(
            len(locations), len(usable_vehicles), starts, ends
        )
        self._routing = pywrapcp.RoutingModel(self._manager)
        arc_cost_callback = self._routing.RegisterTransitMatrix(_travel_matrix(problem, locations))
        self._routing.SetArcCostEvaluatorOfAllVehicles(arc_cost_callback)
        self._add_capacity(
            "Weight",
            [problem.orders.weight_kg[order] * GRAMS_PER_KILOGRAM for order in routable_orders],
            [
                problem.vehicles.weight_capacity_kg[vehicle] * GRAMS_PER_KILOGRAM
                for vehicle in usable_vehicles
            ],
        )
        self._add_capacity(
            "Volume",
            [problem.orders.volume_l[order] * MILLILITRES_PER_LITRE for order in routable_orders],
            [
                problem.vehicles.volume_capacity_l[vehicle] * MILLILITRES_PER_LITRE
                for vehicle in usable_vehicles
            ],
        )

    def _add_capacity(self, name: str, demands: list[float], capacities: list[float]) -> None:
        rounded = [math.ceil(demand - LOAD_SLACK) for demand in demands]
        # A start or end node carries nothing.
        node_demands = rounded + [0] * (2 * len(self._usable_vehicles))
        total = sum(rounded)
        # +inf is no limit (FR-390): a capacity no load can reach.
        limits = [
            total if math.isinf(capacity) else math.floor(capacity + LOAD_SLACK)
            for capacity in capacities
        ]
        demand_callback = self._routing.RegisterUnaryTransitVector(node_demands)
        self._routing.AddDimensionWithVehicleCapacity(
            demand_callback, NO_SLACK_BETWEEN_STOPS, limits, START_EMPTY, name
        )

    def search(self, budget: TimeLimit | SolutionLimit, excluded: frozenset[int]) -> SearchResult:
        params = pywrapcp.DefaultRoutingSearchParameters()
        params.first_solution_strategy = (
            routing_enums_pb2.FirstSolutionStrategy.PARALLEL_CHEAPEST_INSERTION
        )
        params.local_search_metaheuristic = (
            routing_enums_pb2.LocalSearchMetaheuristic.GUIDED_LOCAL_SEARCH
        )
        params.fallback_to_cp_sat_size_threshold = NO_CP_SAT_FALLBACK
        if isinstance(budget, TimeLimit):
            params.time_limit.FromMilliseconds(math.ceil(budget.seconds * MILLISECONDS_PER_SECOND))
        else:
            params.solution_limit = budget.solutions
        found = 0

        def count_solution() -> None:
            nonlocal found
            found += 1

        self._routing.AddAtSolutionCallback(count_solution)
        try:
            assignment = self._routing.SolveWithParameters(params)
        except Exception as error:
            raise SearchFailedError(
                SearchFailure.SOLVER_FAILED, f"{NAME} failed: {type(error).__name__}"
            ) from error
        if assignment is None:
            status = self._routing.status()
            if status == routing_enums_pb2.RoutingSearchStatus.ROUTING_INVALID:
                raise SearchFailedError(
                    SearchFailure.SOLVER_FAILED,
                    f"{NAME} found the model or its search parameters invalid",
                )
            raise SearchFailedError(
                SearchFailure.NO_SOLUTION_WITHIN_BUDGET,
                f"{NAME} found no solution that serves every order "
                f"({routing_enums_pb2.RoutingSearchStatus.Value.Name(status)})",
            )
        return SearchResult(
            Solution(routes=self._routes(assignment), dropped=excluded), SolutionLimit(found)
        )

    def _routes(self, assignment: pywrapcp.Assignment) -> tuple[Route, ...]:
        routes: list[Route] = []
        for model_vehicle, vehicle in enumerate(self._usable_vehicles):
            stops: list[int] = []
            index = assignment.Value(self._routing.NextVar(self._routing.Start(model_vehicle)))
            while not self._routing.IsEnd(index):
                stops.append(self._routable_orders[self._manager.IndexToNode(index)])
                index = assignment.Value(self._routing.NextVar(index))
            if stops:
                routes.append(
                    Route(
                        vehicle=vehicle,
                        driver=int(self._problem.vehicles.driver[vehicle]),
                        start=int(self._problem.vehicles.start_location[vehicle]),
                        end=int(self._problem.vehicles.end_location[vehicle]),
                        stops=tuple(stops),
                    )
                )
        return tuple(routes)


def _travel_matrix(problem: Problem, locations: list[int]) -> list[list[int]]:
    """The search's travel time between every two nodes, in whole seconds rounded up."""
    matrix: list[list[int]] = []
    for origin in locations:
        row: list[int] = []
        for destination in locations:
            base = float(problem.durations[origin, destination])
            if math.isnan(base):
                row.append(NO_ROAD_SECONDS)
            else:
                row.append(math.ceil(problem.travel.upper_bound(base) - CEILING_SLACK))
        matrix.append(row)
    return matrix
