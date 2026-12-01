"""The optimizer's logging: one JSON object per line, in the core's ECS field names (ADR-164).

Every line goes through structlog, the standard library's and uvicorn's included, so each carries
the request's ``traceId`` that the trace middleware binds. A local run reads as text on the console
and writes the JSON to a file. This module imports no FastAPI, so the solver worker can call
``configure_logging`` too.
"""

import logging
import sys
import traceback
from enum import StrEnum
from logging.handlers import RotatingFileHandler
from pathlib import Path
from types import TracebackType
from typing import Any, TextIO

import structlog
from pydantic_settings import BaseSettings, SettingsConfigDict
from structlog.typing import EventDict, Processor, WrappedLogger

_SERVICE_NAME = "dispatchflow-optimizer"
_ECS_VERSION = "8.11"
# The core's levels are Logback's, so one search by level reads both services.
_ECS_LEVELS = {"warning": "WARN", "critical": "ERROR"}
# Like the core's log file, which rolls at 10 MB, keep a week or so of a developer's runs.
_FILE_MAX_BYTES = 10 * 1024 * 1024
_FILE_BACKUPS = 7
# The names of the handlers this module adds, so a second call replaces them and nothing else.
_CONSOLE_HANDLER = "dispatchflow-console"
_FILE_HANDLER = "dispatchflow-file"
_UVICORN_LOGGERS = ("uvicorn", "uvicorn.error")
_UVICORN_ACCESS_LOGGER = "uvicorn.access"

type _ExcInfo = tuple[type[BaseException], BaseException, TracebackType | None]


class LogFormat(StrEnum):
    """How the console writes each line."""

    JSON = "json"
    """One JSON object per line, as the image, Compose and the tests write it."""
    CONSOLE = "console"
    """Readable columns, for a run on a developer's machine."""


class LogSettings(BaseSettings):
    """Where and how the service logs, from ``DISPATCHFLOW_LOG_*`` variables alone (NFR-03).

    No ``env_file`` is set, so a ``.env`` file is never read.
    """

    model_config = SettingsConfigDict(env_prefix="DISPATCHFLOW_LOG_", frozen=True)

    format: LogFormat = LogFormat.JSON
    """The console's format."""
    file: Path | None = None
    """A file that also receives every line as JSON, rolled at 10 MB; none when unset."""


def configure_logging(settings: LogSettings) -> None:
    """Sends every log line through structlog, to the console and to the file the settings name.

    It may be called again: it replaces only the handlers it added. uvicorn's own loggers hand their
    records to the root logger, and its access logger is silenced, since the trace middleware writes
    a line of its own per request.

    Args:
        settings: the console's format and the optional file.

    Raises:
        OSError: the file can't be opened, for example because its folder doesn't exist.
    """
    shared: list[Processor] = [
        structlog.contextvars.merge_contextvars,
        structlog.stdlib.add_log_level,
        structlog.stdlib.add_logger_name,
        structlog.processors.TimeStamper(fmt="iso", utc=True),
    ]
    structlog.configure(
        processors=[*shared, structlog.stdlib.ProcessorFormatter.wrap_for_formatter],
        logger_factory=structlog.stdlib.LoggerFactory(),
        wrapper_class=structlog.stdlib.BoundLogger,
        cache_logger_on_first_use=True,
    )
    # No ExtraAdder: a record's `extra` is dropped, uvicorn's colour codes included.
    json_formatter = structlog.stdlib.ProcessorFormatter(
        foreign_pre_chain=shared,
        processors=[
            structlog.stdlib.ProcessorFormatter.remove_processors_meta,
            _to_ecs,
            structlog.processors.JSONRenderer(),
        ],
    )

    root = logging.getLogger()
    for handler in [h for h in root.handlers if h.get_name() in (_CONSOLE_HANDLER, _FILE_HANDLER)]:
        root.removeHandler(handler)
        handler.close()
    # The stream is read now, not at import, so whatever replaced sys.stdout is written to.
    console = logging.StreamHandler(sys.stdout)
    console.set_name(_CONSOLE_HANDLER)
    console.setFormatter(
        json_formatter
        if settings.format is LogFormat.JSON
        else _console_formatter(shared, sys.stdout)
    )
    root.addHandler(console)
    if settings.file is not None:
        file = RotatingFileHandler(
            settings.file, maxBytes=_FILE_MAX_BYTES, backupCount=_FILE_BACKUPS, encoding="utf-8"
        )
        file.set_name(_FILE_HANDLER)
        file.setFormatter(json_formatter)
        root.addHandler(file)
    root.setLevel(logging.INFO)

    for name in _UVICORN_LOGGERS:
        uvicorn_logger = logging.getLogger(name)
        uvicorn_logger.handlers.clear()
        uvicorn_logger.propagate = True
    # With no handler to reach, uvicorn skips its access line altogether.
    access = logging.getLogger(_UVICORN_ACCESS_LOGGER)
    access.handlers.clear()
    access.propagate = False


def _console_formatter(shared: list[Processor], stream: TextIO) -> logging.Formatter:
    # Colours only on a terminal; structlog decides whether the terminal can show them.
    renderer = (
        structlog.dev.ConsoleRenderer()
        if stream.isatty()
        else structlog.dev.ConsoleRenderer(colors=False)
    )
    return structlog.stdlib.ProcessorFormatter(
        foreign_pre_chain=shared,
        processors=[structlog.stdlib.ProcessorFormatter.remove_processors_meta, renderer],
    )


def _to_ecs(_: WrappedLogger, __: str, event_dict: EventDict) -> EventDict:
    """Renames structlog's keys to the core's ECS fields, and nests every dotted key."""
    level = str(event_dict.pop("level"))
    line: dict[str, Any] = {
        "@timestamp": event_dict.pop("timestamp"),
        "log": {"level": _ECS_LEVELS.get(level, level.upper()), "logger": event_dict.pop("logger")},
        "service": {"name": _SERVICE_NAME},
        "message": event_dict.pop("event"),
    }
    exc_info = _exc_info(event_dict.pop("exc_info", None))
    for key, value in event_dict.items():
        _put(line, key, value)
    if exc_info is not None:
        exc_type, exc, exc_traceback = exc_info
        error = line.setdefault("error", {})
        error.update(
            type=exc_type.__qualname__,
            message=str(exc),
            stack_trace="".join(traceback.format_exception(exc_type, exc, exc_traceback)),
        )
    line["ecs"] = {"version": _ECS_VERSION}
    return line


def _exc_info(value: object) -> _ExcInfo | None:
    """The exception a record or a structlog call carries, whichever way it was passed."""
    if isinstance(value, BaseException):
        return type(value), value, value.__traceback__
    if value is True:
        exc_type, exc, exc_traceback = sys.exc_info()
        return None if exc_type is None or exc is None else (exc_type, exc, exc_traceback)
    if isinstance(value, tuple) and len(value) == 3 and value[0] is not None:
        return value[0], value[1], value[2]
    return None


def _put(line: dict[str, Any], key: str, value: object) -> None:
    """Puts a dotted key in its nested object, as Spring Boot's ECS formatter does in the core."""
    *parents, leaf = key.split(".")
    target = line
    for parent in parents:
        child = target.setdefault(parent, {})
        if not isinstance(child, dict):
            # A plain value already holds that name: keep the key flat rather than lose either.
            line[key] = value
            return
        target = child
    target[leaf] = value
