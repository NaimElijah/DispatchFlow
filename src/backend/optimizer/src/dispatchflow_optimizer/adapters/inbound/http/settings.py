"""The service's settings, read from ``DISPATCHFLOW_*`` variables (NFR-03).

They live in ``http``, not beside the code they set up, because pydantic-settings loads
Pydantic, which a solver process must never import (ADR-131, ADR-051).
"""

from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict

from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel


class LogSettings(BaseSettings):
    """Where and how the service logs, from ``DISPATCHFLOW_LOG_*`` variables alone (NFR-03).

    No ``env_file`` is set, so a ``.env`` file is never read.
    """

    # An empty value reads as unset, as when KEY= in a shell or a Compose file clears a setting.
    model_config = SettingsConfigDict(
        env_prefix="DISPATCHFLOW_LOG_", env_ignore_empty=True, frozen=True
    )

    format: LogFormat = LogFormat.JSON
    """The console's format."""
    file: Path | None = None
    """A file that also receives every line of the HTTP process, as JSON, rolled at 10 MB; none
    when unset. A solver worker writes to its console alone."""
    level: LogLevel = LogLevel.INFO
    """The lowest level written."""


class SolverSettings(BaseSettings):
    """When solves stop and workers restart, from ``DISPATCHFLOW_SOLVER_*`` alone (ADR-199).

    No ``env_file`` is set, so a ``.env`` file is never read.
    """

    model_config = SettingsConfigDict(
        env_prefix="DISPATCHFLOW_SOLVER_", env_ignore_empty=True, frozen=True
    )

    grace_seconds: float = Field(default=30.0, gt=0, allow_inf_nan=False)
    """How long past its limit a solve may run before its worker is killed (BR-32)."""
    longest_limit_seconds: float = Field(default=60.0, gt=0, allow_inf_nan=False)
    """The limit a solution or iteration budget counts as: the longest time limit (NFR-06)."""
    restart_pause_seconds: float = Field(default=30.0, gt=0, allow_inf_nan=False)
    """How long after a worker fails to load the next is started (ADR-199 decision 6)."""
