"""What the HTTP process and a solver worker send each other over the worker's pipe (ADR-051).

Both ends pickle these, so each holds only the application's and the domain's types and plain
values.
"""

from dataclasses import dataclass
from typing import Any, Protocol

from dispatchflow_optimizer.application.outcomes import SolveOutcome
from dispatchflow_optimizer.application.ports import UnknownSolverError, UnsupportedBudgetError
from dispatchflow_optimizer.application.requests import DailyRequest
from dispatchflow_optimizer.domain.errors import InvalidProblemError


class WorkerPipe(Protocol):
    """One end of the pipe. `multiprocessing` gives it another class on Windows than on Linux."""

    def send(self, obj: Any, /) -> None:
        """Pickles and sends one message; raises `OSError` once the other end is gone."""

    def recv(self) -> Any:
        """Waits for one message; raises `EOFError` or `OSError` once the other end is gone."""

    def poll(self, timeout: float | None = 0.0, /) -> bool:
        """Waits up to `timeout` seconds for a message or for the other end to close.

        `None` waits without limit. Returns false if neither happens in time.
        """

    def close(self) -> None:
        """Closes this end, which ends the other end's wait."""


@dataclass(frozen=True)
class Job:
    """One solve to run.

    Attributes:
        request: What to solve.
        trace_id: The HTTP request's trace ID, which every line the solve logs carries (ADR-164).
    """

    request: DailyRequest
    trace_id: str


@dataclass(frozen=True)
class Ready:
    """The worker's first message: it has loaded its solvers and takes jobs."""


@dataclass(frozen=True)
class Finished:
    """The solve ran.

    Attributes:
        outcome: Solved, rejected or failed.
    """

    outcome: SolveOutcome


@dataclass(frozen=True)
class Refused:
    """The use case refused the request, which is the caller's error and not the solver's.

    Attributes:
        error: The refusal. Its message may quote the problem, so the HTTP process neither logs it
            nor puts it in an answer (NFR-19).
    """

    error: UnknownSolverError | UnsupportedBudgetError | InvalidProblemError


@dataclass(frozen=True)
class Defect:
    """The solve raised an error nobody expects.

    Attributes:
        error_type: The error's type name, and nothing else of it: its message may quote the
            problem (NFR-19), and not every error survives pickling.
    """

    error_type: str


type Answer = Finished | Refused | Defect
"""The one answer a worker sends back for a job; a worker killed or dead first sends none."""
