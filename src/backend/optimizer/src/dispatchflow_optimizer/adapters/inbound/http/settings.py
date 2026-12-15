"""The logging's settings, read from ``DISPATCHFLOW_LOG_*`` variables (NFR-03).

They live in ``http``, not beside the setup in ``inbound.logs``, because pydantic-settings loads
Pydantic, which a solver process must never import (ADR-131, ADR-051).
"""

from pathlib import Path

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
    """A file that also receives every line as JSON, rolled at 10 MB; none when unset."""
    level: LogLevel = LogLevel.INFO
    """The lowest level written."""
