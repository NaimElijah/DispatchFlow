"""The OR-Tools solver: the product's solver behind the `Solver` port (ADR-005, FR-17).

It routes a daily problem's orders within each vehicle's weight and volume capacity (BR-05), each
order's window (BR-03), each driver's shift and break reserve (BR-06, BR-105) and each depot's hours
(BR-46). It times every leg on the search's upper bound, so the routes stay feasible when the
validator re-times them (FR-322, ADR-048). Every window is hard, leave-at-door ones included
(ADR-188). In the time dimension a pair with no road takes longer than the date, so no route uses
it. Each routable order is optional at the drop penalty the problem holds for it (BR-54, ADR-049),
so what doesn't fit is dropped and the day still solves (FR-18). A pin keeps an order on the
vehicles that honour it, or drops it (FR-91), and each vehicle used costs the fixed cost (FR-21).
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
from dispatchflow_optimizer.domain.indices import fits_in_int64
from dispatchflow_optimizer.domain.problem import Problem
from dispatchflow_optimizer.domain.rules import LIMIT_TOLERANCE
from dispatchflow_optimizer.domain.solution import Route, Solution

NAME: Final = "ortools"

NO_ROAD_SECONDS: Final = 100_000
"""The arc cost of a pair with no road: above the longest date, 25 hours (ADR-088). In the time
dimension such a pair takes one second more than the date, so it is forbidden on a date of any
length."""

TIME: Final = "Time"

ROUTE_TIME_STARTS_AT_MIDNIGHT: Final = False
"""False, so a route's time cumul isn't fixed to zero: it holds when the route leaves, no earlier
than the bound set on its start."""

FIRST_SOLUTION_STRATEGY: Final = routing_enums_pb2.FirstSolutionStrategy.PATH_CHEAPEST_ARC
"""The heuristic that builds the first solution, which guided local search then improves.

Its first solution may drop an order that fits: it did on 254 of 2,000 small days planted around a
timed plan, parallel cheapest insertion on 12 and local cheapest insertion on 2, and ten solutions
served every order under each. On 200-order days under the product's time limits none of the three
dropped one, and path cheapest arc's plans cost the same or up to 6% less, which is why it stays.
Under a solution limit, a day that large needs a limit chosen for its size (ADR-194).
"""

GRAMS_PER_KILOGRAM: Final = 1_000
MILLILITRES_PER_LITRE: Final = 1_000

ROUNDED_LOADS_PER_TOLERANCE: Final = 1_000
"""How many loads, each moved by up to `LOAD_SLACK` in rounding, add up to `LIMIT_TOLERANCE`. A
route's demands and its vehicle's capacity each count as one."""

LOAD_SLACK: Final = LIMIT_TOLERANCE * GRAMS_PER_KILOGRAM / ROUNDED_LOADS_PER_TOLERANCE
"""How far a load may sit off a whole gram or millilitre and still round to it, in grams or
millilitres.

It absorbs only the binary representation error of a decimal value. A demand of 0.1 + 0.2 kg is
300.00000000000006 g and rounds up to 300, not 301; a capacity of 1.001 kg is 1000.9999999999999 g
and rounds down to 1,001, not 1,000.

Taken in kilograms or litres, the units of `LIMIT_TOLERANCE`, it is a thousandth of that tolerance.
So the slack on fewer than a thousand demands, and on the capacity, never adds up to a load the
validator refuses; a route of the product has at most NFR-05's 200. Grams per kilogram and
millilitres per litre are both 1,000, so one slack serves both. A capacity gets no more than this:
the validator's tolerance added before flooring could lift it to the next whole gram, and the search
would then pack a load the validator refuses as BR-05.
"""

MILLISECONDS_PER_SECOND: Final = 1_000

INT64_MAX_SECONDS: Final = (2**63 - 1) / MILLISECONDS_PER_SECOND
"""int64's largest value, read as milliseconds, in seconds. A time limit above it is refused before
it is multiplied into milliseconds. float64 is coarse this far up, so a limit of exactly this many
seconds still rounds past int64, and a second check refuses it."""

NO_CP_SAT_FALLBACK: Final = 0
"""Turns off OR-Tools' fallback to its other engine, CP-SAT.

It is the node count below which a day the first heuristic can't solve goes to CP-SAT; zero means
never (ADR-184). With its default of 20, only small days get that rescue, so tests would take a
path a real day never takes. CP-SAT also counts as one solution however long it runs, so `reached`
couldn't replay a timed search. With every order droppable there is always a solution, so no day
needs that rescue (ADR-194).
"""

LOCAL_SEARCH_METAHEURISTIC: Final = routing_enums_pb2.LocalSearchMetaheuristic.GUIDED_LOCAL_SEARCH
"""What improves the first solution: it penalises costly arcs, so it can leave a local optimum
(TS §7)."""

NO_SLACK_BETWEEN_STOPS: Final = 0
"""A capacity dimension's slack: a vehicle neither picks up nor sheds load between stops."""

START_EMPTY: Final = True
"""A capacity dimension's cumul adds up the demand of the stops served so far, so it starts at zero
at the depot."""

STALL_FAILURES: Final = 10_000
"""Failures after which a search with no new solution stops and returns its best (ADR-194).

With every order droppable, guided local search never runs out of moves, so on a day where no move
gives a new solution, such as a day of one order, it would never end under a solution limit. This
limit counts from the last solution, never before the first, and applies under both budgets, so a
time-limited solve's `reached` replays it. It never fired on days of 10 to 200
orders under limits of 2 to 30 seconds (ADR-194); #190 measures what checking it costs a
200-stop day.
"""

UNPERFORMED: Final = -1
"""The vehicle variable's value for a node no route visits: a dropped order."""


class OrToolsSolver:
    """Routes the orders with OR-Tools' routing library, within capacity and time.

    The model has one node per order it holds, and a start and an end node per vehicle it holds.

    **What stays out of it.** An order the problem excluded, or whose window holds no whole second
    of the date, is left out and dropped. A vehicle the problem excluded is left out. So is one
    whose empty route, depot to depot, already breaks its time bounds, which would otherwise make
    the whole model infeasible. When travel times keep the triangle inequality, no route with stops
    is shorter than the empty one, so such a vehicle could serve nothing. Road durations are
    expected to keep it; a hand-built matrix need not.

    **Costs and limits.** OR-Tools takes integers.

    - Travel: an arc costs the search's upper bound on the leg's travel time (FR-322, ADR-048), in
      whole seconds.
    - Capacity: two dimensions, in grams and millilitres. Demands are rounded up and capacities
      down, so on a route of fewer than a thousand orders OR-Tools never accepts a load the
      validator refuses (`LOAD_SLACK`).
    - Time: leaving a node takes its service time and then the travel, both rounded up, and a
      vehicle may wait.
    - Windows: each order's window is a hard range on when its service starts, rounded inward with
      no slack, door orders included (ADR-188).
    - Shifts and depot hours: each route leaves no earlier than the validator's
      `earliest_departure`, and is back by the earlier of `shift_return_limit` and its end depot's
      closing, the one definition both read (BR-42). The validator leaves at that departure
      exactly, so it starts each stop no later than planned here.
    - Drops: each order node is a disjunction, which the search may leave out at a penalty. The
      penalty is the problem's drop penalty rounded up, on the arc costs' scale of seconds; the
      factory computed it (BR-126, ADR-100), and the adapter never does.
    - Fixed cost: each vehicle used costs the problem's fixed vehicle cost, rounded up (FR-21).
    - Pins: a pinned order's vehicle is held to -1, which drops it, or to one of the model's
      vehicles that honour its pin: the pinned vehicle, or the one its pinned driver drives. With
      none of them in the model, it is dropped.

    **The search** is guided local search on one thread (TS §7), with OR-Tools' CP-SAT fallback
    off (`NO_CP_SAT_FALLBACK`). It takes no seed and draws no randomness (CP-SAT's seed belongs
    to the fallback), so the same problem and solution limit give the same routes. A time limit
    can reach a different number of solutions from one run to the next. The seed is accepted, as
    the port requires, and not read. With every order droppable the search doesn't run out of
    moves, so it also stops after `STALL_FAILURES` failures without a new solution, under either
    budget (ADR-194).

    A `Solution` carries no drop reasons; `Problem.explain_drop` gives them (ADR-044).

    Four limits follow from the model:

    - The first solution is path cheapest arc's, which may drop an order that a longer search
      serves, such as a priority-1 order behind a nearer priority-5 one.
    - A search that stalls ends before its limit, so a solution limit may not be reached, and a
      time-limited search may stop early where a longer one would have improved (ADR-194). The
      core sends a time limit, and so will the studies once built (ADR-184). Every search in this
      adapter's tests gets a solution limit, but for two that get a time limit (ADR-184, ADR-194);
      the regression gate, once built, sends a solution limit too. On a day where moves keep giving
      solutions the stall never comes: a large solution limit then runs until the worker's
      backstop ends it (ADR-184 decision 6), and a call made without the worker runs until it is
      stopped.
    - Rounding demands up and capacities down costs up to a gram or a millilitre for each, so a
      load that close to a capacity, which the validator accepts, may be refused.
    - Two drop reasons can mislead. A leave-at-door order dropped only for its window is reported
      as displaced or shift (ADR-188). So can be an order whose window falls between two whole
      seconds, which only research inputs send, since the contract carries whole seconds.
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
        """Searches for the cheapest plan, drops included, until the budget or a stall ends it.

        Args:
            problem: A daily problem, built by `ProblemFactory.daily`. A re-optimization's problem
                is refused: To Be Implemented. Its locked stops and start times aren't modelled
                yet.
            start: Must be None. A warm start from the current routes (FR-280) is refused: To Be
                Implemented.
            budget: A time limit or a solution limit.
            seed: Not read, since the search draws no randomness (ADR-005).

        Returns:
            One route per vehicle that serves an order, and as dropped every order on no route:
            those kept out of the search and those it left out. `reached` is a `SolutionLimit`
            of the number of solutions found, which replays the search. With no vehicle to put
            in the model, nothing is searched: every order is dropped, and `reached` is 1.

        Raises:
            NotImplementedError: "To Be Implemented." (ADR-132) for a warm start or a
                re-optimization's problem.
            UnsupportedBudgetError: If the budget is an iteration limit, which OR-Tools cannot
                count, or a limit that isn't finite, positive and within int64.
            SearchFailedError: `NO_SOLUTION_WITHIN_BUDGET` if OR-Tools returns no solution from a
                valid model, which, with every order droppable, only a time limit too short for
                the first one can cause. `SOLVER_FAILED` if OR-Tools fails, finds the model or
                its parameters invalid, or a value of the problem doesn't fit in its integers.
                Inputs built without the contract, as research inputs are, can reach the last. So
                can a request with a huge service time, fixed vehicle cost or door-window rate:
                the contract sets no `maximum` on any of them.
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
        usable = problem.vehicles.usable()
        if not usable:
            # OR-Tools aborts the whole process on a model with no vehicle, so none is built. Every
            # order is dropped, and the drop explainer names NO_VEHICLE_AVAILABLE for each one that
            # has a location (FR-223). The one empty solution is the one found.
            return SearchResult(
                Solution(routes=(), dropped=frozenset(every_order)), SolutionLimit(1)
            )
        try:
            horizon = _last_second_of_date(problem)
            usable_vehicles = tuple(
                vehicle for vehicle in usable if _can_drive_empty_route(problem, vehicle, horizon)
            )
            unservable = [
                order
                for order in routable_orders
                if (window := _window_seconds(problem, order, horizon))[0] > window[1]
            ]
        except OverflowError as error:
            raise SearchFailedError(
                SearchFailure.SOLVER_FAILED, f"{NAME} cannot hold a value of the problem in int64"
            ) from error
        if not usable_vehicles:
            # No vehicle's empty route fits, so every order is dropped and nothing is searched.
            return SearchResult(
                Solution(routes=(), dropped=frozenset(every_order)), SolutionLimit(1)
            )
        # OR-Tools can't hold an empty range: an order with no whole second in its window stays out
        # and is dropped (ADR-188).
        modelled_orders = tuple(order for order in routable_orders if order not in unservable)
        try:
            model = _Model(problem, modelled_orders, usable_vehicles, horizon)
        except OverflowError as error:
            raise SearchFailedError(
                SearchFailure.SOLVER_FAILED, f"{NAME} cannot hold a value of the problem in int64"
            ) from error
        return model.search(budget, excluded | frozenset(unservable))


def _require_usable_limit(budget: TimeLimit | SolutionLimit) -> None:
    """Refuses a limit that isn't finite and positive or doesn't fit in int64.

    OR-Tools would reject such a limit, misread it as no solution, or fail to convert it. A time
    limit's seconds are checked against `INT64_MAX_SECONDS` before they are multiplied, since
    multiplying a huge number gives inf.
    """
    if isinstance(budget, TimeLimit):
        seconds = budget.seconds
        fits = (
            math.isfinite(seconds)
            and 0 < seconds <= INT64_MAX_SECONDS
            and fits_in_int64(math.ceil(seconds * MILLISECONDS_PER_SECOND))
        )
    else:
        fits = budget.solutions >= 1 and fits_in_int64(budget.solutions)
    if not fits:
        raise UnsupportedBudgetError(
            f"{NAME} takes a {type(budget).__name__} only if it is finite, positive and fits in "
            "int64"
        )


def _round_up_cost(cost: float) -> int:
    """A cost rounded up to whole seconds.

    Raises:
        OverflowError: If it doesn't fit in int64. OR-Tools' overloaded functions raise a bare
            `TypeError` for such a number, which would pass as a defect here.
    """
    whole = math.ceil(float(cost))
    if not fits_in_int64(whole):
        raise OverflowError("a cost is past int64")
    return whole


class _Model:
    """One solve's routing model.

    It holds the nodes, the arc costs, the time and capacity dimensions, the fixed vehicle cost, and
    each order's drop penalty and pin.
    """

    def __init__(
        self,
        problem: Problem,
        routable_orders: tuple[int, ...],
        usable_vehicles: tuple[int, ...],
        horizon: int,
    ) -> None:
        self._problem = problem
        self._horizon = horizon
        self._routable_orders = routable_orders
        self._usable_vehicles = usable_vehicles
        # Nodes: the orders in the model, then each vehicle's start and end.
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
        arc_cost_callback = self._routing.RegisterTransitMatrix(
            [[NO_ROAD_SECONDS if seconds is None else seconds for seconds in row] for row in travel]
        )
        self._routing.SetArcCostEvaluatorOfAllVehicles(arc_cost_callback)
        self._add_travel_times_and_windows(travel)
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
        self._routing.SetFixedCostOfAllVehicles(
            _round_up_cost(problem.penalties.fixed_vehicle_cost)
        )
        self._add_drops_and_pins()

    def _add_drops_and_pins(self) -> None:
        problem = self._problem
        for node, order in enumerate(self._routable_orders):
            index = self._manager.NodeToIndex(node)
            self._routing.AddDisjunction([index], _round_up_cost(problem.drop_penalties[order]))
            pin = problem.orders.pin(order)
            if pin is None:
                continue
            honouring_model_vehicles = [
                model_vehicle
                for model_vehicle, vehicle in enumerate(self._usable_vehicles)
                if vehicle == pin.vehicle
                or (pin.driver is not None and int(problem.vehicles.driver[vehicle]) == pin.driver)
            ]
            self._routing.VehicleVar(index).SetValues([UNPERFORMED, *honouring_model_vehicles])

    def _add_travel_times_and_windows(self, travel: list[list[int | None]]) -> None:
        problem = self._problem
        horizon = self._horizon
        # A pair with no road takes longer than the date, however long the date is.
        no_road = horizon + 1
        services = [
            math.ceil(float(problem.orders.service_s[order])) for order in self._routable_orders
        ] + [0] * (2 * len(self._usable_vehicles))
        # Leaving a node takes its service, then the travel; the dimension's slack is waiting.
        transit = [
            [service + (no_road if seconds is None else seconds) for seconds in row]
            for service, row in zip(services, travel, strict=True)
        ]
        time_callback = self._routing.RegisterTransitMatrix(transit)
        self._routing.AddDimension(
            time_callback, horizon, horizon, ROUTE_TIME_STARTS_AT_MIDNIGHT, TIME
        )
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
        # +inf is no limit (FR-390): a capacity no load can pass.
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
        params.first_solution_strategy = FIRST_SOLUTION_STRATEGY
        params.local_search_metaheuristic = LOCAL_SEARCH_METAHEURISTIC
        params.fallback_to_cp_sat_size_threshold = NO_CP_SAT_FALLBACK
        if isinstance(budget, TimeLimit):
            params.time_limit.FromMilliseconds(math.ceil(budget.seconds * MILLISECONDS_PER_SECOND))
        else:
            params.solution_limit = budget.solutions
        found = 0
        solver = self._routing.solver()
        failures_at_last_solution = 0

        def count_solution() -> None:
            nonlocal found, failures_at_last_solution
            found += 1
            failures_at_last_solution = solver.Failures()

        def has_stalled() -> bool:
            # Before the first solution, nothing counts: the limit never fails a solve.
            return found > 0 and solver.Failures() - failures_at_last_solution >= STALL_FAILURES

        self._routing.AddAtSolutionCallback(count_solution)
        self._routing.AddSearchMonitor(solver.CustomLimit(has_stalled))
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
                f"{NAME} found no solution within its budget "
                f"({routing_enums_pb2.RoutingSearchStatus.Value.Name(status)})",
            )
        routes = self._to_routes(assignment)
        served = {stop for route in routes for stop in route.stops}
        dropped = excluded | {order for order in self._routable_orders if order not in served}
        return SearchResult(Solution(routes=routes, dropped=dropped), SolutionLimit(found))

    def _to_routes(self, assignment: pywrapcp.Assignment) -> tuple[Route, ...]:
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


def _travel_matrix(problem: Problem, locations: list[int]) -> list[list[int | None]]:
    """The search's travel time between every two nodes, in whole seconds; None for no road."""
    return [
        [_longest_travel_seconds(problem, origin, destination) for destination in locations]
        for origin in locations
    ]


def _longest_travel_seconds(problem: Problem, origin: int, destination: int) -> int | None:
    """The search's upper bound on one leg, in whole seconds rounded up, or None with no road."""
    base = float(problem.durations[origin, destination])
    if math.isnan(base):
        return None
    return math.ceil(problem.travel.longest_buffered_time(base))


def _last_second_of_date(problem: Problem) -> int:
    """The date's last whole second, which bounds every time in the model."""
    return math.floor(problem.day_length)


def _window_seconds(problem: Problem, order: int, horizon: int) -> tuple[int, int]:
    """An order's window in whole seconds inside the date, rounded inward.

    It is empty, its start past its end, when it holds no whole second of the date. It rounds with
    no slack, so the search never plans a start the validator finds outside the
    window, even where several times on one route each sit a little past a whole second.
    """
    opens = max(math.ceil(float(problem.orders.window_start[order])), 0)
    closes = min(math.floor(float(problem.orders.window_end[order])), horizon)
    return opens, closes


def _route_bounds(problem: Problem, vehicle: int, horizon: int) -> tuple[int, int]:
    """When a vehicle's route may leave and by when it must be back, in whole seconds.

    Both are rounded inward and kept inside the date. The departure is the validator's own
    `earliest_departure`, and the return the earlier of its `shift_return_limit` and the end depot's
    closing, so the model and the validator read one definition (BR-42). The shift lies inside the
    date, so the return is finite even when the end depot keeps no hours.
    """
    driver = int(problem.vehicles.driver[vehicle])
    latest = min(
        shift_return_limit(problem, driver)[0],
        float(problem.vehicles.end_depot_closes[vehicle]),
    )
    leaves = max(math.ceil(earliest_departure(problem, vehicle)), 0)
    returns = min(math.floor(latest), horizon)
    return leaves, returns


def _can_drive_empty_route(problem: Problem, vehicle: int, horizon: int) -> bool:
    """Whether a vehicle's empty route, start depot to end depot, fits its time bounds."""
    leaves, returns = _route_bounds(problem, vehicle, horizon)
    start = int(problem.vehicles.start_location[vehicle])
    end = int(problem.vehicles.end_location[vehicle])
    travel = _longest_travel_seconds(problem, start, end)
    return travel is not None and leaves + travel <= returns
