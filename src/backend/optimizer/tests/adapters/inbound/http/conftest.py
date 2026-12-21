"""Gives each HTTP test the logging it would have in a fresh process, and puts it back afterwards.

`create_app()` configures the process's logging, so without this one test's handlers, levels or
bound trace ID would reach the next.
"""

import logging
import warnings
from collections.abc import Iterator

import pytest
import structlog

_SETTINGS = (
    "DISPATCHFLOW_LOG_FORMAT",
    "DISPATCHFLOW_LOG_FILE",
    "DISPATCHFLOW_LOG_LEVEL",
    "DISPATCHFLOW_SOLVER_GRACE_SECONDS",
    "DISPATCHFLOW_SOLVER_LONGEST_LIMIT_SECONDS",
    "DISPATCHFLOW_SOLVER_RESTART_PAUSE_SECONDS",
)
_UVICORN_LOGGERS = ("uvicorn", "uvicorn.error", "uvicorn.access", "uvicorn.asgi")
# The test client logs each request it sends, with its URL, which no running service writes.
_TEST_CLIENT_LOGGER = "httpx2"


@pytest.fixture(autouse=True)
def isolated_logging(monkeypatch: pytest.MonkeyPatch) -> Iterator[None]:
    for setting in _SETTINGS:
        monkeypatch.delenv(setting, raising=False)
    root = logging.getLogger()
    root_handlers, root_level = list(root.handlers), root.level
    uvicorn = {
        name: (list(logger.handlers), logger.propagate, logger.level)
        for name, logger in ((name, logging.getLogger(name)) for name in _UVICORN_LOGGERS)
    }
    showwarning = warnings.showwarning
    test_client = logging.getLogger(_TEST_CLIENT_LOGGER)
    test_client_level = test_client.level
    test_client.setLevel(logging.WARNING)
    yield
    test_client.setLevel(test_client_level)
    # Only the handlers the setup added are closed: pytest's capture handlers are the same
    # instances at setup and at teardown, so they are among those kept.
    for handler in list(root.handlers):
        if handler not in root_handlers:
            root.removeHandler(handler)
            handler.close()
    root.setLevel(root_level)
    for name, (handlers, propagate, level) in uvicorn.items():
        logger = logging.getLogger(name)
        logger.handlers = handlers
        logger.propagate = propagate
        logger.setLevel(level)
    warnings.showwarning = showwarning
    structlog.reset_defaults()
    structlog.contextvars.clear_contextvars()
