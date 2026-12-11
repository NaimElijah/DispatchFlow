"""The OR-Tools solver: the product's solver behind the `Solver` port (ADR-005, FR-17).

It routes a daily problem's orders within each vehicle's weight and volume capacity (BR-05), each
order's window (BR-03), each driver's shift and break reserve (BR-06, BR-105) and each depot's hours
(BR-46), all timed on the search's upper bound so the validator's re-timed routes stay feasible
(FR-322, ADR-048). Every window is hard, leave-at-door ones included (ADR-188). A pair with no road
costs more than the longest date, so the time dimension forbids it. Pins are not modelled, so the
validator may reject a route that breaks one, and neither is the fixed cost per vehicle used
(FR-21), so the search doesn't try to use fewer vehicles.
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
from dispatchflow_optimizer.domain.feasibility import earliest_departure, shift_return_limit
from dispatchflow_optimizer.domain.indices import in_int64
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.solution import Route, Solution
from dispatchflow_optimizer.domain.travel_time import CEILING_SLACK

NAME: Final = "ortools"

NO_ROAD_SECONDS: Final = 100_000
"""The travel of a pair with no road: above the longest date, 25 hours (ADR-088), so the time
dimension forbids the pair."""

TIME: Final = "Time"

NO_START_AT_ZERO: Final = False
"""A route's time cumul starts at its departure, not at midnight."""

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

WHOLE_SECOND_SLACK: Final = CEILING_SLACK
"""Seconds a time may sit off a whole second and still round to it, as `CEILING_SLACK` allows."""


class OrToolsSolver:
    """Routes the orders with OR-Tools' routing library, within capacity and time.

    The model has one node per routable order and a start and an end node per vehicle that can work.
    Its arc cost is the search's upper bound on travel (FR-322, ADR-048), in whole seconds, and its
    two capacity dimensions are in grams and millilitres, since OR-Tools takes integers. Demands are
    rounded up and capacities down, so OR-Tools never accepts a load the validator refuses.

    Its time dimension adds each stop's service time to the travel out of it, both rounded up, and
    lets a vehicle wait. Each order's window is a hard range on when its service starts, rounded
    inward, door orders included (ADR-188). Each route leaves no earlier than the validator's
    `earliest_departure` and is back by the earlier of `shift_return_limit` and its end depot's
    closing, the one definition both read (BR-42). The validator leaves at that departure exactly,
    so each of its arrivals is no later than the one planned here, and it waits where this waited.
    A vehicle whose empty route, depot to depot, already breaks those bounds can serve nothing and
    stays out of the model, which it would otherwise make infeasible.

    Every routable order must be served: a day the fleet cannot serve whole has no solution, until
    drops arrive (#176).

    The search is guided local search on one thread (TS §7), with OR-Tools' CP-SAT fallback off
    (`NO_CP_SAT_FALLBACK`). The routing search takes no seed and draws no randomness, and CP-SAT's
    seed belongs to the fallback, so the same problem and solution limit give the same routes; a
    time limit reaches a different number of solutions on each run. The seed is accepted, as the
    port requires, and not read.

    Three limits follow from the model:

    - A day whose loads the first heuristic can't pack has no solution, even when a packing exists,
      until drops arrive (#176). It fails at once, whatever its size.
    - Guided local search may never reach a solution limit. On a hard day, where few moves lead
      anywhere, it runs until the process is stopped. A day of tight windows is one: its first
      solution may be its only feasible one (ADR-188). The core sends a time limit; tests, the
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
        usable_vehicles = tuple(
            vehicle for vehicle in problem.vehicles.usable() if _can_work(problem, vehicle)
        )
        if not problem.vehicles.usable():
            # OR-Tools aborts the whole process on a model with no vehicle, so none is built. Every
            # order is dropped, and the drop explainer names it NO_VEHICLE_AVAILABLE (FR-223). The
            # one empty solution is the one found.
            return SearchResult(
                Solution(routes=(), dropped=frozenset(every_order)), SolutionLimit(1)
            )
        if not usable_vehicles:
            if routable_orders:
                raise SearchFailedError(
                    SearchFailure.NO_SOLUTION_WITHIN_BUDGET,
                    f"{NAME} has no vehicle whose shift and depot hours leave time for a route",
                )
            return SearchResult(Solution(routes=(), dropped=excluded), SolutionLimit(1))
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
        travel = _travel_matrix(problem, locations)
        arc_cost_callback = self._routing.RegisterTransitMatrix(travel)
        self._routing.SetArcCostEvaluatorOfAllVehicles(arc_cost_callback)
        self._add_time(travel)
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

    def _add_time(self, travel: list[list[int]]) -> None:
        problem = self._problem
        horizon = math.floor(problem.day_length + WHOLE_SECOND_SLACK)
        services = [
            _seconds_up(float(problem.orders.service_s[order])) for order in self._routable_orders
        ] + [0] * (2 * len(self._usable_vehicles))
        # Leaving a node takes its service, then the travel; the dimension's slack is waiting.
        transit = [
            [service + seconds for seconds in row]
            for service, row in zip(services, travel, strict=True)
        ]
        time_callback = self._routing.RegisterTransitMatrix(transit)
        self._routing.AddDimension(time_callback, horizon, horizon, NO_START_AT_ZERO, TIME)
        time = self._routing.GetDimensionOrDie(TIME)
        for node, order in enumerate(self._routable_orders):
            opens, closes = _window_seconds(problem, order, horizon)
            time.CumulVar(self._manager.NodeToIndex(node)).SetRange(opens, closes)
        for model_vehicle, vehicle in enumerate(self._usable_vehicles):
            leaves, returns = _route_bounds(problem, vehicle, horizon)
            time.CumulVar(self._routing.Start(model_vehicle)).SetMin(leaves)
            time.CumulVar(self._routing.End(model_vehicle)).SetMax(returns)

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
    return [
        [_travel(problem, origin, destination) for destination in locations] for origin in locations
    ]


def _travel(problem: Problem, origin: int, destination: int) -> int:
    """The search's upper bound on one leg, in whole seconds rounded up.

    A pair with no road takes `NO_ROAD_SECONDS`, more than any date holds.
    """
    base = float(problem.durations[origin, destination])
    if math.isnan(base):
        return NO_ROAD_SECONDS
    return _seconds_up(problem.travel.upper_bound(base))


def _seconds_up(seconds: float) -> int:
    return math.ceil(seconds - WHOLE_SECOND_SLACK)


def _seconds_down(seconds: float) -> int:
    return math.floor(seconds + WHOLE_SECOND_SLACK)


def _window_seconds(problem: Problem, order: int, horizon: int) -> tuple[int, int]:
    """An order's window in whole seconds inside the date, rounded inward."""
    opens = max(_seconds_up(float(problem.orders.window_start[order])), 0)
    closes = min(_seconds_down(float(problem.orders.window_end[order])), horizon)
    return opens, closes


def _route_bounds(problem: Problem, vehicle: int, horizon: int) -> tuple[int, int]:
    """When a vehicle's route may leave and by when it must be back, in whole seconds.

    Both are rounded inward and kept inside the date. The validator's own `earliest_departure` and
    `shift_return_limit` give both, so the two read one definition (BR-42); an end depot with no
    hours closes at +inf, clamped to the date's end.
    """
    driver = int(problem.vehicles.driver[vehicle])
    latest = min(
        shift_return_limit(problem, driver)[0],
        float(problem.vehicles.end_depot_closes[vehicle]),
    )
    leaves = max(_seconds_up(earliest_departure(problem, vehicle)), 0)
    returns = horizon if math.isinf(latest) else min(_seconds_down(latest), horizon)
    return leaves, returns


def _can_work(problem: Problem, vehicle: int) -> bool:
    """Whether a vehicle's empty route, start depot to end depot, fits its time bounds."""
    horizon = math.floor(problem.day_length + WHOLE_SECOND_SLACK)
    leaves, returns = _route_bounds(problem, vehicle, horizon)
    start = int(problem.vehicles.start_location[vehicle])
    end = int(problem.vehicles.end_location[vehicle])
    return leaves + _travel(problem, start, end) <= returns
