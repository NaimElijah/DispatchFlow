"""The solver registry finds a solver by name, with no default (ADR-004, FR-20)."""

import pytest

from dispatchflow_optimizer.application.ports import SolverRegistry, UnknownSolverError
from tests.application.fakes import FakeSolver, serving


def test_given_two_solvers_when_names_read_then_in_the_order_given() -> None:
    registry = SolverRegistry([FakeSolver(serving(0), name="b"), FakeSolver(serving(0), name="a")])

    assert registry.names() == ("b", "a")


def test_given_a_held_name_when_got_then_that_solver() -> None:
    wanted = FakeSolver(serving(0), name="b")
    registry = SolverRegistry([FakeSolver(serving(0), name="a"), wanted])

    assert registry.get("b") is wanted


def test_given_a_name_not_held_when_got_then_unknown_solver_error_naming_it() -> None:
    # Two held, so a registry that falls back to its first solver would answer (ADR-004).
    registry = SolverRegistry([FakeSolver(serving(0), name="a"), FakeSolver(serving(0), name="c")])

    with pytest.raises(UnknownSolverError, match="'b'"):
        registry.get("b")


def test_given_no_solvers_when_got_then_unknown_solver_error() -> None:
    # No default: an empty registry falls back to nothing.
    with pytest.raises(UnknownSolverError):
        SolverRegistry([]).get("ortools")


def test_given_two_solvers_of_one_name_when_built_then_value_error() -> None:
    # No document says which would win, so the registry refuses the pair when it is built.
    with pytest.raises(ValueError, match="'a'"):
        SolverRegistry([FakeSolver(serving(0), name="a"), FakeSolver(serving(1), name="a")])
