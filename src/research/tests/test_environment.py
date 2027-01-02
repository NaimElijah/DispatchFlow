"""The research environment has the optimizer and PyVRP, and PyVRP can solve in it."""

from importlib.util import find_spec

from pyvrp import Model
from pyvrp.stop import MaxIterations


def test_given_the_research_environment_when_looked_up_then_optimizer_and_pyvrp_installed() -> None:
    assert find_spec("dispatchflow_optimizer") is not None
    assert find_spec("pyvrp") is not None


# pyproject.toml drops matplotlib, which PyVRP declares (ADR-209): this fails if a later PyVRP needs
# it to load or to solve.
def test_given_a_depot_and_one_customer_when_pyvrp_solves_then_it_drives_there_and_back() -> None:
    model = Model()
    depot_location = model.add_location(0, 0)
    customer_location = model.add_location(3, 4)
    depot = model.add_depot(depot_location)
    model.add_client(customer_location, delivery=1)
    model.add_vehicle_type(capacity=1, start_depot=depot, end_depot=depot)
    model.add_edge(depot_location, customer_location, distance=5)
    model.add_edge(customer_location, depot_location, distance=7)

    result = model.solve(stop=MaxIterations(10), seed=1)

    assert result.is_feasible()
    assert result.cost() == 12
