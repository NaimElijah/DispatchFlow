"""The optimizer's logging: one JSON object per line, in the core's ECS field names (ADR-164).

Every line goes through structlog, the standard library's and uvicorn's included, so each carries
the ``traceId`` that ``bind_trace_id`` bound to its context. A local run reads as text on the
console and writes the JSON to a file.

This module sits in ``inbound``, beside ``http`` and ``worker`` rather than in either, because both
call it. It imports only the standard library and structlog: ``spawn`` re-imports a worker's modules
in every solver process, which must never load FastAPI or Pydantic (ADR-131, ADR-051). So the
settings, read through pydantic-settings, live in ``http.settings`` and arrive here as plain values.
"""

import contextlib
import json
import logging
import math
import sys
import time
import traceback
import warnings
from collections.abc import Iterator, Mapping, Sequence
from datetime import UTC, datetime
from enum import StrEnum
from logging.handlers import RotatingFileHandler
from pathlib import Path
from types import TracebackType
from typing import Any, TextIO, override

import structlog
from structlog.typing import EventDict, ExcInfo, Processor, WrappedLogger

_SERVICE_NAME = "dispatchflow-optimizer"
# The field both services name the request's trace ID by (ADR-164 decision 3).
_TRACE_ID = "traceId"
_ECS_VERSION = "8.11"
# The core's levels are Logback's, so one search by level reads both services.
_ECS_LEVELS = {"warning": "WARN", "critical": "ERROR"}
# Roll at 10 MB, as the core's log file does, and keep 7 old files: 70 MB of runs, whatever span of
# time that covers. The core keeps 7 days of its files instead.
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
# The logger the standard library's own warning capture writes to.
_WARNINGS_LOGGER = "py.warnings"
# The line's own members. An event key under one of them goes under `labels` instead, so it can
# neither replace the member nor break the line.
_LINE_MEMBERS = frozenset({"@timestamp", "log", "service", "message", "error", "ecs"})
_LABELS = "labels"
# The messages of the lines that stand in for one that couldn't be rendered or written (ADR-165).
_UNRENDERED = "A log line could not be written as JSON"
_UNWRITTEN = "A log line could not be written"
# Where a stand-in line names what stopped the line, beside the logged error's own type.
_WRITE_ERROR = "write_error"
_TRACEBACK_HEADER = "Traceback (most recent call last):\n"
_CAUSE_SEPARATOR = "\nThe above exception was the direct cause of the following exception:\n\n"
_CONTEXT_SEPARATOR = "\nDuring handling of the above exception, another exception occurred:\n\n"
_ERRORS_SEPARATOR = "; "
# A validation error's location part longer than any field name the models declare is a dict key.
_LONGEST_FIELD_NAME = 64
_UNNAMED_PART = "*"
# The errors whose location ends in a key the client sent, which no field declares: a model's and a
# validated call's.
_UNKNOWN_KEY_ERRORS = frozenset({"extra_forbidden", "unexpected_keyword_argument"})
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
    their records to the root logger and take its level, so uvicorn's ``--log-level`` changes
    nothing; its access logger is silenced, since the trace middleware writes a line of its own per
    request. Nothing below DEBUG is written, whatever the level. A Python warning becomes a line
    naming its category and where it was raised, never its text. It installs the process's warning
    hook, so it runs first in a process, outside any ``warnings.catch_warnings`` block: a worker
    calls it before it imports a solver.

    Args:
        log_format: how the console writes each line; the file is always JSON.
        file: a file that also receives every line, rolled at 10 MB; ``None`` for none.
        level: the lowest level written, by every logger, uvicorn's included.

    Raises:
        OSError: the file can't be opened, for example because its folder doesn't exist.
    """
    context: list[Processor] = [
        structlog.contextvars.merge_contextvars,
        structlog.stdlib.add_log_level,
        structlog.stdlib.add_logger_name,
    ]
    # A structlog call is stamped when it is made. A library's record is formatted once per
    # handler, so its line takes the record's own time instead.
    own: list[Processor] = [*context, structlog.processors.TimeStamper(fmt="iso", utc=True)]
    foreign: list[Processor] = [*context, _stamp_when_created]
    structlog.configure(
        processors=[*own, structlog.stdlib.ProcessorFormatter.wrap_for_formatter],
        logger_factory=structlog.stdlib.LoggerFactory(),
        wrapper_class=structlog.stdlib.BoundLogger,
        # A module-level logger, such as trace.py's, is a proxy that caches its first chain when
        # this is on, so a later call would never reach it.
        cache_logger_on_first_use=False,
    )
    # No ExtraAdder: a record's `extra` is dropped, uvicorn's colour codes included.
    json_formatter = structlog.stdlib.ProcessorFormatter(
        foreign_pre_chain=foreign,
        processors=[structlog.stdlib.ProcessorFormatter.remove_processors_meta, _render],
    )

    root = logging.getLogger()
    for handler in [h for h in root.handlers if h.get_name() in (_CONSOLE_HANDLER, _FILE_HANDLER)]:
        root.removeHandler(handler)
        handler.close()
    # The stream is read now, not at import, so whatever replaced sys.stdout is written to.
    console = _ConsoleHandler(sys.stdout)
    console.set_name(_CONSOLE_HANDLER)
    console.setLevel(_LOWEST_WRITTEN)
    console.addFilter(_NO_VALIDATION_INPUT)
    console.setFormatter(
        json_formatter if log_format is LogFormat.JSON else _console_formatter(foreign, sys.stdout)
    )
    root.addHandler(console)
    if file is not None:
        file_handler = _FileHandler(
            file, maxBytes=_FILE_MAX_BYTES, backupCount=_FILE_BACKUPS, encoding="utf-8"
        )
        file_handler.set_name(_FILE_HANDLER)
        file_handler.setLevel(_LOWEST_WRITTEN)
        file_handler.addFilter(_NO_VALIDATION_INPUT)
        file_handler.setFormatter(json_formatter)
        root.addHandler(file_handler)
    root.setLevel(logging.getLevelNamesMapping()[level])

    for name in _UVICORN_LOGGERS:
        uvicorn_logger = logging.getLogger(name)
        uvicorn_logger.handlers.clear()
        uvicorn_logger.propagate = True
        # uvicorn sets INFO before it calls the factory; the root's level is the one setting.
        uvicorn_logger.setLevel(logging.NOTSET)
    # With no handler to reach, uvicorn skips its access line altogether.
    access = logging.getLogger(_UVICORN_ACCESS_LOGGER)
    access.handlers.clear()
    access.propagate = False
    warnings.showwarning = _log_warning


def _log_warning(
    message: Warning | str,
    category: type[Warning],
    filename: str,
    lineno: int,
    file: TextIO | None = None,
    line: str | None = None,
) -> None:
    """Writes a Python warning as a line whose fields name its category and where it was raised.

    Never its text, unlike ``logging.captureWarnings``: a warning's text can quote a value, as
    Pydantic's serializer warnings quote the input they met (ADR-165).
    """
    structlog.stdlib.get_logger(_WARNINGS_LOGGER).warning(
        "A Python warning was raised",
        **{"warning.category": category.__name__, "warning.file": filename, "warning.line": lineno},
    )


def bind_trace_id(trace_id: str) -> None:
    """Makes ``trace_id`` the one value bound to every line the current context logs from now on.

    It clears whatever the context held first, so nothing an earlier unit of work bound reaches the
    next one's lines. The trace middleware calls it when a request starts (ADR-165).

    Args:
        trace_id: the W3C trace-id, 32 lower-case hex digits.
    """
    structlog.contextvars.clear_contextvars()
    structlog.contextvars.bind_contextvars(**{_TRACE_ID: trace_id})


class _NoValidationInput(logging.Filter):
    """Rewrites a validation error given as a record's message or argument by its errors' places.

    The standard library formats such a record's message before any processor runs, and a
    validation error's text quotes the input it refused (ADR-165).
    """

    @override
    def filter(self, record: logging.LogRecord) -> bool:
        record.msg = _without_input(record.msg)
        if isinstance(record.args, tuple):
            record.args = tuple(_without_input(argument) for argument in record.args)
        elif isinstance(record.args, Mapping):
            record.args = {key: _without_input(value) for key, value in record.args.items()}
        return True


def _without_input(value: object) -> object:
    """A validation error as its errors' locations and types; any other value as it is."""
    if isinstance(value, BaseException):
        errors = _validation_errors_in(_chain(value))
        if errors is not None:
            return _ERRORS_SEPARATOR.join(_located_type(error) for error in errors)
    return value


_NO_VALIDATION_INPUT = _NoValidationInput()


class _ConsoleHandler(logging.StreamHandler[TextIO]):
    """The console's handler, reporting a line it can't write on stderr without its values."""

    @override
    def handleError(self, record: logging.LogRecord) -> None:
        _report_unwritten(record)


class _FileHandler(RotatingFileHandler):
    """The file's handler, reporting a line it can't write on stderr without its values."""

    @override
    def handleError(self, record: logging.LogRecord) -> None:
        _report_unwritten(record)


def _report_unwritten(record: logging.LogRecord) -> None:
    """Writes to stderr one JSON line holding none of the record's values.

    It stands in for the standard library's report, which prints the record's message and
    arguments, which carry every field of a structlog line, and the exception being handled, a
    validation error's input included (ADR-165).
    """
    stream = sys.stderr
    if stream is None:  # pythonw runs with no stderr at all.
        return
    failure = sys.exc_info()[1]
    line = _value_free_line(
        _iso(record.created),
        record.levelname.lower(),
        record.name,
        _logged_error_type(record, failure),
        failure,
        _UNWRITTEN,
    )
    # A stderr that fails too has nowhere left to report to: the standard library gives up as well.
    with contextlib.suppress(OSError):
        stream.write(json.dumps(line) + "\n")


def _logged_error_type(record: logging.LogRecord, failure: BaseException | None) -> str | None:
    """The type of the exception the record was logged with, if any."""
    logged = record.exc_info or (
        record.msg.get("exc_info") if isinstance(record.msg, Mapping) else None
    )
    if logged is True:
        # structlog resolves exc_info=True only when it formats; the exception being handled then
        # is the context of the failure that stopped the write.
        logged = None if failure is None else failure.__context__
    found = _exc_info(logged)
    return None if found is None else found[0].__qualname__


def _stamp_when_created(_: WrappedLogger, __: str, event_dict: EventDict) -> EventDict:
    """Stamps a library's line with the time its record was created, as structlog stamps its own."""
    record = event_dict.get("_record")
    created = record.created if isinstance(record, logging.LogRecord) else time.time()
    event_dict["timestamp"] = _iso(created)
    return event_dict


def _console_formatter(foreign: list[Processor], stream: TextIO) -> logging.Formatter:
    # Colours only on a terminal; structlog decides whether the terminal can show them. With Rich
    # installed, structlog's default traceback prints every frame's local variables, so the
    # console takes the plain one.
    renderer = (
        structlog.dev.ConsoleRenderer(exception_formatter=_console_traceback)
        if stream.isatty()
        else structlog.dev.ConsoleRenderer(colors=False, exception_formatter=_console_traceback)
    )
    return structlog.stdlib.ProcessorFormatter(
        foreign_pre_chain=foreign,
        processors=[structlog.stdlib.ProcessorFormatter.remove_processors_meta, renderer],
    )


def _console_traceback(sio: TextIO, exc_info: ExcInfo) -> None:
    """The plain traceback, without the messages when a validation error is in the chain."""
    chain = _chain(exc_info[1])
    if _validation_errors_in(chain) is None:
        structlog.dev.plain_traceback(sio, exc_info)
    else:
        sio.write("\n" + _stack_trace_without_messages(chain).rstrip("\n"))


def _render(_: WrappedLogger, __: str, event_dict: EventDict) -> str:
    """The line as one JSON object in the core's ECS fields, whatever its fields hold.

    A key that is no string is written as its text, a NaN or an infinity as a string, and any other
    value JSON can't hold as its ``repr()``. A line that still can't be written, such as one with a
    value that refers to itself, becomes a line holding no field's value: the standard library would
    otherwise drop it and print every field to stderr (ADR-165).
    """
    timestamp, level, logger = (event_dict.get(key) for key in ("timestamp", "level", "logger"))
    logged = _exc_info(event_dict.get("exc_info"))
    logged_error = None if logged is None else logged[0].__qualname__
    try:
        return json.dumps(_jsonable(_to_ecs(event_dict), ()), default=repr)
    # Broad on purpose: whatever the failure, the line is replaced, and the failure named in it.
    except Exception as failure:
        return json.dumps(
            _value_free_line(
                str(timestamp), str(level), str(logger), logged_error, failure, _UNRENDERED
            )
        )


def _jsonable(value: object, holders: tuple[int, ...]) -> object:
    """``value`` with what JSON can't hold made text; ``holders`` are the containers it sits in.

    Raises:
        ValueError: the value holds itself, so it can't be written.
    """
    if isinstance(value, BaseException):
        # An exception given as a field is written as the line's own error would be, so a
        # validation error's input never reaches it.
        return _error(type(value), value, value.__traceback__)
    if isinstance(value, float) and not math.isfinite(value):
        # The names Java's Double.toString() gives them, as the core writes them.
        return "NaN" if math.isnan(value) else ("Infinity" if value > 0 else "-Infinity")
    if not isinstance(value, dict | list | tuple):
        return value
    if id(value) in holders:
        raise ValueError("a logged value holds itself")
    inner = (*holders, id(value))
    if isinstance(value, dict):
        return {_json_key(key): _jsonable(item, inner) for key, item in value.items()}
    return [_jsonable(item, inner) for item in value]


def _json_key(key: object) -> object:
    # JSON writes these kinds of key itself; any other becomes its text, as a UUID's does.
    return key if key is None or isinstance(key, str | int | float) else str(key)


def _value_free_line(
    timestamp: str,
    level: str,
    logger: str,
    logged_error: str | None,
    failure: BaseException | None,
    message: str,
) -> dict[str, Any]:
    """A line in place of one that couldn't be rendered or written, holding none of its values.

    It keeps the type of the exception the line was logged with, a class name holding no value, so
    a search by ``error.type`` still finds it, and names what stopped the line under ``labels``.
    The trace ID is the one bound to the context: one given in the call is a value like any other.
    """
    line: dict[str, Any] = {
        "@timestamp": timestamp,
        "log": {"level": _ecs_level(level), "logger": logger},
        "service": {"name": _SERVICE_NAME},
        "message": message,
    }
    trace_id = structlog.contextvars.get_contextvars().get(_TRACE_ID)
    if isinstance(trace_id, str):
        line[_TRACE_ID] = trace_id
    if logged_error is not None:
        line["error"] = {"type": logged_error}
    if failure is not None:
        line[_LABELS] = {_WRITE_ERROR: type(failure).__qualname__}
    line["ecs"] = {"version": _ECS_VERSION}
    return line


def _ecs_level(level: str) -> str:
    return _ECS_LEVELS.get(level, level.upper())


def _iso(seconds: float) -> str:
    """An instant as structlog's ``TimeStamper(fmt="iso", utc=True)`` writes it."""
    return datetime.fromtimestamp(seconds, tz=UTC).isoformat().replace("+00:00", "Z")


def _to_ecs(event_dict: EventDict) -> dict[str, Any]:
    """Renames structlog's keys to the core's ECS fields, and nests every dotted key."""
    line: dict[str, Any] = {
        "@timestamp": event_dict.pop("timestamp"),
        "log": {
            "level": _ecs_level(str(event_dict.pop("level"))),
            "logger": event_dict.pop("logger"),
        },
        "service": {"name": _SERVICE_NAME},
        # structlog leaves the key out when a call gives no message.
        "message": event_dict.pop("event", ""),
    }
    exc_info = _exc_info(event_dict.pop("exc_info", None))
    # Plain keys first, then dotted ones by depth, so a dotted field joins a dict of its name, or
    # stays flat beside a plain value, whichever order the call and the context gave them in.
    fields = sorted(event_dict.items(), key=lambda field: field[0].count("."))
    relocated = [(k, v) for k, v in fields if k.partition(".")[0] in _LINE_MEMBERS]
    for key, value in fields:
        if key.partition(".")[0] not in _LINE_MEMBERS:
            _put(line, key, value)
    # After the rest, so labels bound to the context are joined rather than replaced.
    for key, value in relocated:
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

    A location also holds keys the client chose: the keys of a dict the input carried, and the
    unknown key a model that forbids extra keys refused. That unknown key, and any part that is no
    ASCII name a field could have, is written ``*`` (ADR-165).
    """
    loc = error.get("loc", ())
    parts = [_location_part(part) for part in (loc if isinstance(loc, list | tuple) else ())]
    error_type = error.get("type")
    if error_type in _UNKNOWN_KEY_ERRORS and parts:
        parts[-1] = _UNNAMED_PART
    return f"{'.'.join(parts)}: {error_type}"


def _location_part(part: object) -> str:
    if isinstance(part, int):
        return str(part)
    if (
        isinstance(part, str)
        and part.isascii()
        and part.isidentifier()
        and len(part) <= _LONGEST_FIELD_NAME
    ):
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
