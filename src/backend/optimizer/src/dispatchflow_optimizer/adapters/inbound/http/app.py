"""The FastAPI application that serves the optimization API."""

from enum import StrEnum

from fastapi import FastAPI
from pydantic import BaseModel

from dispatchflow_optimizer.adapters.inbound.http.settings import LogSettings
from dispatchflow_optimizer.adapters.inbound.http.trace import TraceMiddleware
from dispatchflow_optimizer.adapters.inbound.logs import configure_logging


class ProbeStatus(StrEnum):
    """What a health probe reports."""

    UP = "UP"


class Probe(BaseModel):
    """A health probe's answer."""

    status: ProbeStatus


def create_app() -> FastAPI:
    """Builds the optimizer's HTTP application.

    It configures the process's logging first, from the ``DISPATCHFLOW_LOG_*`` variables, so every
    line the service writes is JSON carrying its request's trace ID (ADR-164).

    Returns:
        The FastAPI application serving the optimization API.

    Raises:
        pydantic.ValidationError: a ``DISPATCHFLOW_LOG_*`` variable holds a value it can't use.
        OSError: the log file can't be opened.
    """
    settings = LogSettings()
    configure_logging(settings.format, settings.file, settings.level)
    # contracts/optimization-api is the API's description (ADR-006), so the service publishes no
    # generated spec or docs pages of its own.
    app = FastAPI(title="DispatchFlow optimizer", openapi_url=None, docs_url=None, redoc_url=None)
    app.add_middleware(TraceMiddleware)

    @app.get("/health/liveness")
    def liveness() -> Probe:
        return Probe(status=ProbeStatus.UP)

    return app
