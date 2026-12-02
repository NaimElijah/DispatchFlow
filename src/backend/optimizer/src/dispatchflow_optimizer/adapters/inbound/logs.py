"""The optimizer's logging: one JSON object per line, in the core's ECS field names (ADR-164).

Every line goes through structlog, the standard library's and uvicorn's included, so each carries
the ``traceId`` that ``bind_trace_id`` bound to its context. A local run reads as text on the
console and writes the JSON to a file.

This module sits in ``inbound``, beside ``http`` and ``worker`` rather than in either, because both
call it. It imports only the standard library and structlog: ``spawn`` re-imports a worker's modules
in every solver process, which must never load FastAPI or Pydantic (ADR-131, ADR-051). So the
settings, read through pydantic-settings, live in ``http.settings`` and arrive here as plain values.
"""

import logging
import sys
import traceback
from collections.abc import Iterator, Mapping, Sequence
from enum import StrEnum
from logging.handlers import RotatingFileHandler
from pathlib import Path
from types import TracebackType
from typing import Any, TextIO

import structlog
from structlog.typing import EventDict, ExcInfo, Processor, WrappedLogger

_SERVICE_NAME = "dispatchflow-optimizer"
# The field both services name the request's trace ID by (ADR-164 decision 3).
_TRACE_ID = "traceId"
_ECS_VERSION = "8.11"
# The core's levels are Logback's, so one search by level reads both services.
_ECS_LEVELS = {"warning": "WARN", "critical": "ERROR"}
# Like the core's log file, roll at 10 MB, and keep 7 old files: 70 MB of runs by size, whatever
# span of time that covers.
_FILE_MAX_BYTES = 10 * 1024 * 1024
_FILE_BACKUPS = 7
# The names of the handlers this module adds, so a second call replaces them and nothing else.
_CONSOLE_HANDLER = "dispatchflow-console"
_FILE_HANDLER = "dispatchflow-file"
# uvicorn's --log-level trace makes its loggers write whole ASGI scopes (headers, path, query and
# the client's address) at level 5. No handler writes below DEBUG, whatever a logger's own level.
_LOWEST_WRITTEN = logging.DEBUG
_UVICORN_LOGGERS = ("uvicorn", "uvicorn.error")
_UVICORN_ACCESS_LOGGER = "uvicorn.access"
# The line's own members. An event key under one of them goes under `labels` instead, so it can
# neither replace the member nor break the line.
_LINE_MEMBERS = frozenset({"@timestamp", "log", "service", "message", "error", "ecs"})
_LABELS = "labels"
_TRACEBACK_HEADER = "Traceback (most recent call last):\n"
_CAUSE_SEPARATOR = "\nThe above exception was the direct cause of the following exception:\n\n"
_CONTEXT_SEPARATOR = "\nDuring handling of the above exception, another exception occurred:\n\n"
_ERRORS_SEPARATOR = "; "
# A validation error's location part longer than any field name the models declare is a dict key.
_LONGEST_FIELD_NAME = 64
_UNNAMED_PART = "*"
_BUILTINS = "builtins"


class LogFormat(StrEnum):
    """How the console writes each line."""

    JSON = "json"
    """One JSON object per line, as the image, Compose and the tests write it."""
    CONSOLE = "console"
    """Readable columns, for a run on a developer's machine."""


class LogLevel(StrEnum):
    """The lowest level the service writes, named as the standard library names it."""

    DEBUG = "DEBUG"
    INFO = "INFO"
    WARNING = "WARNING"
    ERROR = "ERROR"


def configure_logging(log_format: LogFormat, file: Path | None, level: LogLevel) -> None:
    """Sends every log line through structlog, to the console and to the file, if one is given.

    It may be called again: it replaces only the handlers it added, and the new configuration
    applies to every logger, those created before the call included. uvicorn's own loggers hand
    their records to the root logger, and its access logger is silenced, since the trace middleware
    writes a line of its own per request. Nothing below DEBUG is written, whatever the level.

    Args:
        log_format: how the console writes each line; the file is always JSON.
        file: a file that also receives every line, rolled at 10 MB; ``None`` for none.
        level: the lowest level written.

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
        # A module-level logger, such as trace.py's, is a proxy that caches its first chain when
        # this is on, so a later call would never reach it.
        cache_logger_on_first_use=False,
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
    console.setLevel(_LOWEST_WRITTEN)
    console.setFormatter(
        json_formatter if log_format is LogFormat.JSON else _console_formatter(shared, sys.stdout)
    )
    root.addHandler(console)
    if file is not None:
        file_handler = RotatingFileHandler(
            file, maxBytes=_FILE_MAX_BYTES, backupCount=_FILE_BACKUPS, encoding="utf-8"
        )
        file_handler.set_name(_FILE_HANDLER)
        file_handler.setLevel(_LOWEST_WRITTEN)
        file_handler.setFormatter(json_formatter)
        root.addHandler(file_handler)
    root.setLevel(logging.getLevelNamesMapping()[level])

    for name in _UVICORN_LOGGERS:
        uvicorn_logger = logging.getLogger(name)
        uvicorn_logger.handlers.clear()
        uvicorn_logger.propagate = True
    # With no handler to reach, uvicorn skips its access line altogether.
    access = logging.getLogger(_UVICORN_ACCESS_LOGGER)
    access.handlers.clear()
    access.propagate = False


def bind_trace_id(trace_id: str) -> None:
    """Makes ``trace_id`` the one value bound to every line the current context logs from now on.

    It clears whatever the context held first, so nothing an earlier unit of work bound reaches the
    next one's lines. The trace middleware calls it when a request starts (ADR-165).

    Args:
        trace_id: the W3C trace-id, 32 lower-case hex digits.
    """
    structlog.contextvars.clear_contextvars()
    structlog.contextvars.bind_contextvars(**{_TRACE_ID: trace_id})


def _console_formatter(shared: list[Processor], stream: TextIO) -> logging.Formatter:
    # Colours only on a terminal; structlog decides whether the terminal can show them. With Rich
    # installed, structlog's default traceback prints every frame's local variables, so the
    # console takes the plain one.
    renderer = (
        structlog.dev.ConsoleRenderer(exception_formatter=_console_traceback)
        if stream.isatty()
        else structlog.dev.ConsoleRenderer(colors=False, exception_formatter=_console_traceback)
    )
    return structlog.stdlib.ProcessorFormatter(
        foreign_pre_chain=shared,
        processors=[structlog.stdlib.ProcessorFormatter.remove_processors_meta, renderer],
    )


def _console_traceback(sio: TextIO, exc_info: ExcInfo) -> None:
    """The plain traceback, without the messages when a validation error is in the chain."""
    chain = _chain(exc_info[1])
    if _validation_errors_in(chain) is None:
        structlog.dev.plain_traceback(sio, exc_info)
    else:
        sio.write("\n" + _stack_trace_without_messages(chain).rstrip("\n"))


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
    relocated = {k: v for k, v in event_dict.items() if k.partition(".")[0] in _LINE_MEMBERS}
    for key, value in event_dict.items():
        if key not in relocated:
            _put(line, key, value)
    # After the rest, so labels bound to the context are joined rather than replaced.
    for key, value in relocated.items():
        _put(line, f"{_LABELS}.{key}", value)
    if exc_info is not None:
        line["error"] = _error(*exc_info)
    line["ecs"] = {"version": _ECS_VERSION}
    return line


def _error(
    exc_type: type[BaseException], exc: BaseException, exc_traceback: TracebackType | None
) -> dict[str, str]:
    """An exception's ECS fields, without the messages when a validation error is in the chain.

    A validation error's message, Pydantic's and FastAPI's alike, quotes each input it rejected,
    which may be a customer's name or place. Its errors' locations and types say what was wrong.
    """
    chain = _chain(exc)
    errors = _validation_errors_in(chain)
    if errors is None:
        return {
            "type": exc_type.__qualname__,
            "message": str(exc),
            "stack_trace": "".join(traceback.format_exception(exc_type, exc, exc_traceback)),
        }
    return {
        "type": exc_type.__qualname__,
        "message": _ERRORS_SEPARATOR.join(_located_type(error) for error in errors),
        "stack_trace": _stack_trace_without_messages(chain),
    }


def _chain(exc: BaseException) -> list[BaseException]:
    """The exception and the causes and contexts the standard traceback prints, newest first."""
    chain: list[BaseException] = []
    seen: set[int] = set()
    current: BaseException | None = exc
    while current is not None and id(current) not in seen:
        chain.append(current)
        seen.add(id(current))
        if current.__cause__ is not None:
            current = current.__cause__
        elif current.__suppress_context__:
            current = None
        else:
            current = current.__context__
    return chain


def _validation_errors_in(chain: Sequence[BaseException]) -> list[Mapping[Any, Any]] | None:
    """The errors of the first exception in the chain with an ``errors()``, as Pydantic's has.

    An exception group's members count too, at any depth, since the standard traceback prints
    each member's message.
    """
    for exc in _with_group_members(chain):
        errors = getattr(exc, "errors", None)
        if callable(errors):
            found = errors()
            return (
                [error for error in found if isinstance(error, Mapping)]
                if isinstance(found, list | tuple)
                else []
            )
    return None


def _with_group_members(
    chain: Sequence[BaseException], seen: set[int] | None = None
) -> Iterator[BaseException]:
    # One set for the whole walk: a member raised out of its group has the group as its context,
    # while the group still holds it.
    seen = set() if seen is None else seen
    for exc in chain:
        if id(exc) in seen:
            continue
        seen.add(id(exc))
        yield exc
        if isinstance(exc, BaseExceptionGroup):
            for member in exc.exceptions:
                yield from _with_group_members(_chain(member), seen)


def _located_type(error: Mapping[Any, Any]) -> str:
    """One validation error as its location and type, such as ``latitude: float_parsing``.

    A location also holds the keys of a dict the input carried, which the client chose: a part
    that is no name a field could have is written ``*``.
    """
    loc = error.get("loc", ())
    parts = loc if isinstance(loc, list | tuple) else ()
    location = ".".join(_location_part(part) for part in parts)
    return f"{location}: {error.get('type')}"


def _location_part(part: object) -> str:
    if isinstance(part, int):
        return str(part)
    if isinstance(part, str) and part.isidentifier() and len(part) <= _LONGEST_FIELD_NAME:
        return part
    return _UNNAMED_PART


def _stack_trace_without_messages(chain: Sequence[BaseException]) -> str:
    """The standard traceback's layout, oldest first, with each exception's type but no message."""
    parts: list[str] = []
    for exc in reversed(chain):
        if parts:
            parts.append(_CAUSE_SEPARATOR if exc.__cause__ is not None else _CONTEXT_SEPARATOR)
        frames = traceback.format_tb(exc.__traceback__)
        if frames:
            parts.append(_TRACEBACK_HEADER)
            parts.extend(frames)
        parts.append(f"{_type_name(type(exc))}\n")
    return "".join(parts)


def _type_name(exc_type: type[BaseException]) -> str:
    module = exc_type.__module__
    return exc_type.__qualname__ if module == _BUILTINS else f"{module}.{exc_type.__qualname__}"


def _exc_info(value: object) -> ExcInfo | None:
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
        # A copy, so a dict the caller logged is never changed by the fields joined to it.
        child = target[parent] = dict(child)
        target = child
    target[leaf] = value
