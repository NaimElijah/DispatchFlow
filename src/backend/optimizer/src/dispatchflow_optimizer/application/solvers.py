"""The solver list: the names and versions `GET /v1/solvers` answers with (ADR-004, ADR-044).

To Be Implemented. It comes with the core's solver choice (`PlanningSettingsQueries.listSolvers`).
"""

from dispatchflow_optimizer.application.outcomes import SolverInfo
from dispatchflow_optimizer.application.ports import SolverRegistry


class ListSolvers:
    """Lists the solvers a request may choose from (FR-20, ADR-004).

    To Be Implemented.
    """

    def __init__(self, solvers: SolverRegistry) -> None:
        """Holds the registry it lists.

        Args:
            solvers: The service's registry, which holds only FR-20's solvers: OR-Tools, and the
                DispatchFlow solver once it is built. The baseline's is never in it, so never
                listed (FR-39).
        """
        self._solvers = solvers

    def run(self) -> tuple[SolverInfo, ...]:
        """Lists every solver the registry holds, in the registry's order.

        Returns:
            Each solver's name and version.

        Raises:
            NotImplementedError: To Be Implemented.
        """
        raise NotImplementedError("To Be Implemented.")
