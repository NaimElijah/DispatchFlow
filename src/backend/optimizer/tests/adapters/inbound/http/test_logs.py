"""The service's logging: the lines it writes, its settings and what the lines leave out.

`test_trace.py` holds how a request gets its trace ID.
"""

import io
import json
import logging
import logging.config
import re
import sys
import uuid
import warnings
from collections import Counter
from collections.abc import Callable
from logging.handlers import RotatingFileHandler
from pathlib import Path

import pytest
import structlog
import uvicorn.config
from fastapi.testclient import TestClient
from pydantic import BaseModel, ConfigDict, ValidationError, validate_call

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.adapters.inbound.http.settings import LogSettings
from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel, bind_trace_id
from tests.adapters.inbound.http.lines import REQUEST_HANDLED, parse_json_lines, parse_request_lines
from tests.adapters.inbound.http.uvicorn_call import call_as_uvicorn

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
TRACEPARENT = f"00-{TRACE_ID}-00f067aa0ba902b7-01"
LOGGER = "dispatchflow_optimizer.tests"
PHONE = "0501234567"
PERSONAL_INPUT = f"Dana Cohen {PHONE}"
# Named, so a stack trace's copy of the line that sends it shows the name and not the text.
UNKNOWN_KEY = "Dana_Cohen"
HEBREW_KEY = "דנה"
# uvicorn's --log-level trace logs whole ASGI scopes at this level.
UVICORN_TRACE = 5


class Stop(BaseModel):
    latitude: float


def _log_with_stdlib_exception(exc: Exception) -> None:
    logging.getLogger(LOGGER).exception("Solve failed")


def _log_with_structlog_exception(exc: Exception) -> None:
    structlog.stdlib.get_logger(LOGGER).exception("Solve failed")


def _log_with_structlog_exc_info(exc: Exception) -> None:
    structlog.stdlib.get_logger(LOGGER).error("Solve failed", exc_info=exc)


def _stop_validation_error() -> ValidationError:
    try:
        Stop.model_validate({"latitude": PERSONAL_INPUT})
    except ValidationError as exc:
        return exc
    raise AssertionError("the stop validated")


def test_given_uvicorns_own_logger_when_it_writes_then_its_line_is_json(
    capsys: pytest.CaptureFixture[str],
) -> None:
    # uvicorn's command line applies its own configuration before it calls the factory.
    logging.config.dictConfig(uvicorn.config.LOGGING_CONFIG)
    create_app()

    # uvicorn passes its coloured copy of the message as `extra`, full of terminal escape codes.
    logging.getLogger("uvicorn.error").info(
        "Started server process [%d]",
        42,
        extra={"color_message": "Started server process [[36m%d[0m]"},
    )

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["message"] == "Started server process [42]"
    assert line["log"] == {"level": "INFO", "logger": "uvicorn.error"}
    assert "color_message" not in line
    assert captured.err == ""


def test_given_a_librarys_record_when_it_is_written_then_it_carries_the_time_it_was_created(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()
    record = logging.LogRecord(
        "uvicorn.error", logging.INFO, __file__, 1, "Started server process", None, None
    )
    record.created = 1_700_000_000.5

    logging.getLogger("uvicorn.error").handle(record)

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["@timestamp"] == "2023-11-14T22:13:20.500000Z"


def test_given_uvicorns_access_logger_when_it_writes_then_nothing_is_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    logging.config.dictConfig(uvicorn.config.LOGGING_CONFIG)
    create_app()

    logging.getLogger("uvicorn.access").info(
        '%s - "%s %s HTTP/%s" %d', "127.0.0.1:5000", "GET", f"/v1/x/{PHONE}", "1.1", 200
    )

    captured = capsys.readouterr()
    assert captured.out == ""
    assert captured.err == ""
    assert not logging.getLogger("uvicorn.access").hasHandlers()


@pytest.mark.parametrize(
    ("level", "written"),
    [
        (logging.DEBUG, None),
        (logging.INFO, "INFO"),
        (logging.WARNING, "WARN"),
        (logging.ERROR, "ERROR"),
        (logging.CRITICAL, "ERROR"),
    ],
)
def test_given_a_level_when_a_line_is_logged_then_it_carries_the_cores_ecs_fields(
    capsys: pytest.CaptureFixture[str], level: int, written: str | None
) -> None:
    create_app()

    logging.getLogger(LOGGER).log(level, "Solve ran past its limit")

    lines = parse_json_lines(capsys.readouterr().out)
    if written is None:
        assert lines == []
        return
    (line,) = lines
    assert re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d+Z", line["@timestamp"])
    assert line["log"] == {"level": written, "logger": LOGGER}
    assert line["message"] == "Solve ran past its limit"
    assert line["service"] == {"name": "dispatchflow-optimizer"}
    assert line["ecs"] == {"version": "8.11"}


@pytest.mark.parametrize(
    ("setting", "level", "written"),
    [
        ("ERROR", logging.INFO, False),
        ("INFO", logging.INFO, True),
        ("INFO", logging.DEBUG, False),
        ("DEBUG", logging.DEBUG, True),
    ],
)
def test_given_a_level_when_uvicorns_logger_writes_then_only_lines_at_or_above_it_are_written(
    capsys: pytest.CaptureFixture[str],
    monkeypatch: pytest.MonkeyPatch,
    setting: str,
    level: int,
    written: bool,
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_LEVEL", setting)
    # uvicorn's command line sets its own loggers' level before it calls the factory.
    logging.config.dictConfig(uvicorn.config.LOGGING_CONFIG)
    create_app()

    logging.getLogger("uvicorn.error").log(level, "Shutting down")

    assert len(parse_json_lines(capsys.readouterr().out)) == (1 if written else 0)


def test_given_the_debug_level_when_a_health_probe_is_answered_then_its_line_is_written(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_LEVEL", "DEBUG")

    TestClient(create_app()).get("/health/liveness")

    (line,) = parse_request_lines(capsys.readouterr().out)
    assert line["log"]["level"] == "DEBUG"
    assert line["http"]["route"] == "/health/liveness"


def test_given_a_level_the_service_doesnt_know_when_it_starts_then_it_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_LEVEL", "LOUD")

    with pytest.raises(ValidationError):
        create_app()


@pytest.mark.parametrize("log_level", ["DEBUG", "INFO"])
def test_given_uvicorns_trace_level_when_it_logs_a_scope_then_nothing_is_written(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, log_level: str
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_LEVEL", log_level)
    create_app()
    asgi = logging.getLogger("uvicorn.asgi")
    asgi.setLevel(UVICORN_TRACE)

    asgi.log(UVICORN_TRACE, "ASGI [%d] Started scope=%s", 1, {"path": f"/v1/x/{PHONE}"})

    captured = capsys.readouterr()
    assert captured.out == ""
    assert captured.err == ""


def test_given_a_dotted_field_when_logged_then_it_nests_as_in_the_core(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", **{"solve.stops": 3, "solve.routes": 1})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["solve"] == {"stops": 3, "routes": 1}


def test_given_a_dotted_field_under_a_plain_one_when_logged_then_both_are_kept(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", solve=1, **{"solve.stops": 3})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["solve"] == 1
    assert line["solve.stops"] == 3


def test_given_a_dotted_field_before_a_plain_one_of_its_name_when_logged_then_both_are_kept(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", **{"solve.stops": 3}, solve=1)

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["solve"] == 1
    assert line["solve.stops"] == 3


def test_given_a_dict_bound_to_the_request_when_a_dotted_field_joins_it_then_both_are_kept(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()
    # The context's values come after the call's own fields.
    structlog.contextvars.bind_contextvars(labels={"lane": "daily"})

    structlog.stdlib.get_logger(LOGGER).info("Solve retried", **{"labels.attempt": 2})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {"lane": "daily", "attempt": 2}


@pytest.mark.parametrize("key", ["log", "message", "error", "service", "ecs", "@timestamp"])
def test_given_a_field_named_like_a_member_of_the_line_when_logged_then_it_goes_under_labels(
    capsys: pytest.CaptureFixture[str], key: str
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solve failed", **{key: "CODE"})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {key: "CODE"}
    assert line["message"] == "Solve failed"
    assert line["log"] == {"level": "INFO", "logger": LOGGER}
    assert line["service"] == {"name": "dispatchflow-optimizer"}
    assert line["ecs"] == {"version": "8.11"}
    assert "error" not in line


def test_given_a_dotted_field_under_a_member_of_the_line_when_logged_then_it_goes_under_labels(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solve failed", **{"log.reason": "CODE"})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {"log": {"reason": "CODE"}}
    assert line["log"] == {"level": "INFO", "logger": LOGGER}


def test_given_a_dotted_labels_field_beside_a_member_named_one_when_logged_then_both_are_kept(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solve failed", **{"labels.log.reason": 1}, log=2)

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {"log": 2}
    assert line["labels.log.reason"] == 1


def test_given_labels_bound_to_the_request_when_a_member_named_field_is_logged_then_both_stay(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()
    structlog.contextvars.bind_contextvars(labels={"lane": "daily"})

    structlog.stdlib.get_logger(LOGGER).info("Solve timed out", error="SOLVER_TIMEOUT")

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {"lane": "daily", "error": "SOLVER_TIMEOUT"}


def test_given_a_callers_dict_when_a_dotted_field_joins_it_then_the_callers_dict_is_unchanged(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()
    solve = {"stops": 3}

    structlog.stdlib.get_logger(LOGGER).info("Solved", solve=solve, **{"solve.routes": 1})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["solve"] == {"stops": 3, "routes": 1}
    assert solve == {"stops": 3}


def test_given_a_dict_keyed_by_objects_when_logged_then_its_keys_are_written_as_text(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", **{"solve.per_route": {uuid.UUID(int=1): 3}})

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["solve"]["per_route"] == {"00000000-0000-0000-0000-000000000001": 3}
    assert captured.err == ""


@pytest.mark.parametrize(
    ("number", "written"),
    [(float("nan"), "NaN"), (float("inf"), "Infinity"), (float("-inf"), "-Infinity")],
)
def test_given_a_number_json_cant_hold_when_logged_then_it_is_written_as_text(
    capsys: pytest.CaptureFixture[str], number: float, written: str
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", **{"solve.cost": number, "gaps": [number]})

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["solve"]["cost"] == written
    assert line["gaps"] == [written]


def test_given_a_call_with_no_message_when_logged_then_its_line_is_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info()

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["message"] == ""
    assert captured.err == ""


@pytest.mark.parametrize(
    ("method", "level", "logged_error"),
    [("exception", "ERROR", {"type": "ValidationError"}), ("warning", "WARN", None)],
)
def test_given_a_field_no_line_can_hold_when_logged_during_an_error_then_no_output_holds_a_value(
    capsys: pytest.CaptureFixture[str], method: str, level: str, logged_error: dict[str, str] | None
) -> None:
    create_app()
    bind_trace_id(TRACE_ID)
    looped: dict[str, object] = {}
    looped["itself"] = looped

    try:
        Stop.model_validate({"latitude": PERSONAL_INPUT})
    except ValidationError:
        # A trace ID given in the call is a value like any other: the line keeps the bound one.
        getattr(structlog.stdlib.get_logger(LOGGER), method)(
            "Solve rejected", stops=looped, customer=PERSONAL_INPUT, traceId=PERSONAL_INPUT
        )

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["message"] == "A log line could not be written as JSON"
    assert line["log"] == {"level": level, "logger": LOGGER}
    assert line["traceId"] == TRACE_ID
    assert line.get("error") == logged_error
    assert line["labels"] == {"write_error": "ValueError"}
    members = {"@timestamp", "log", "service", "message", "traceId", "labels", "ecs"}
    assert set(line) == members | ({"error"} if logged_error else set())
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


class _Full(io.StringIO):
    """A file on a full disk."""

    def write(self, text: str) -> int:
        raise OSError(28, "No space left on device")


class _Unwritable(io.StringIO):
    """A console that can't encode what it is given, as a Windows pipe can't encode Hebrew."""

    def write(self, text: str) -> int:
        raise UnicodeEncodeError("cp1252", text, 0, 1, "character maps to <undefined>")


def test_given_a_console_that_cant_write_a_line_when_logged_then_stderr_gets_a_line_with_no_value(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setattr(sys, "stdout", _Unwritable())
    create_app()
    bind_trace_id(TRACE_ID)

    try:
        Stop.model_validate({"latitude": PERSONAL_INPUT})
    except ValidationError:
        structlog.stdlib.get_logger(LOGGER).exception("Solve rejected", customer=PERSONAL_INPUT)

    err = capsys.readouterr().err
    (line,) = parse_json_lines(err)
    assert line["message"] == "A log line could not be written"
    assert line["log"] == {"level": "ERROR", "logger": LOGGER}
    assert line["traceId"] == TRACE_ID
    assert line["error"] == {"type": "ValidationError"}
    assert line["labels"] == {"write_error": "UnicodeEncodeError"}
    assert "Dana Cohen" not in err
    assert PHONE not in err


def test_given_a_file_that_cant_write_a_line_when_logged_then_stderr_gets_a_line_with_no_value(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FILE", str(tmp_path / "optimizer.log"))
    create_app()
    bind_trace_id(TRACE_ID)
    # A full disk, put where the file handler writes: its stream is the one place to fail it.
    (file_handler,) = [
        h for h in logging.getLogger().handlers if isinstance(h, RotatingFileHandler)
    ]
    opened = file_handler.stream
    assert opened is not None
    opened.close()
    monkeypatch.setattr(file_handler, "stream", _Full())

    try:
        Stop.model_validate({"latitude": PERSONAL_INPUT})
    except ValidationError:
        structlog.stdlib.get_logger(LOGGER).warning("Solve rejected", customer=PERSONAL_INPUT)

    err = capsys.readouterr().err
    (line,) = parse_json_lines(err)
    assert line["message"] == "A log line could not be written"
    assert line["log"] == {"level": "WARN", "logger": LOGGER}
    assert line["traceId"] == TRACE_ID
    assert "error" not in line
    assert line["labels"] == {"write_error": "OSError"}
    assert "Dana Cohen" not in err
    assert PHONE not in err


def test_given_a_python_warning_when_it_is_raised_then_its_line_names_its_category_not_its_text(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()
    bind_trace_id(TRACE_ID)

    with warnings.catch_warnings():
        warnings.simplefilter("always")
        # Pydantic's serializer warnings quote the value they met, as this one does.
        warnings.warn(f"serialized value may not be as expected: {PERSONAL_INPUT}", stacklevel=1)

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["log"] == {"level": "WARN", "logger": "py.warnings"}
    assert line["message"] == "A Python warning was raised"
    assert line["warning"]["category"] == "UserWarning"
    assert line["warning"]["file"].endswith("test_logs.py")
    assert isinstance(line["warning"]["line"], int)
    assert line["traceId"] == TRACE_ID
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_an_error_field_beside_an_exception_when_logged_then_both_are_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        raise ValueError("no vehicle fits")
    except ValueError:
        structlog.stdlib.get_logger(LOGGER).exception("Solve failed", error="CODE")

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["labels"] == {"error": "CODE"}
    assert line["error"]["type"] == "ValueError"
    assert line["error"]["message"] == "no vehicle fits"


@pytest.mark.parametrize(
    "log_it",
    [
        pytest.param(_log_with_stdlib_exception, id="stdlib exception"),
        pytest.param(_log_with_structlog_exception, id="structlog exception"),
        pytest.param(_log_with_structlog_exc_info, id="structlog error with exc_info"),
    ],
)
def test_given_an_exception_when_logged_then_its_line_carries_its_type_message_and_stack_trace(
    capsys: pytest.CaptureFixture[str], log_it: Callable[[Exception], None]
) -> None:
    create_app()

    try:
        raise ValueError("no vehicle fits")
    except ValueError as exc:
        log_it(exc)

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["error"]["type"] == "ValueError"
    assert line["error"]["message"] == "no vehicle fits"
    assert "Traceback" in line["error"]["stack_trace"]
    assert "no vehicle fits" in line["error"]["stack_trace"]
    assert line["log"]["level"] == "ERROR"
    assert "exc_info" not in line
    assert "exception" not in line


def test_given_a_validation_error_when_logged_then_no_line_quotes_its_input(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).error("Solve rejected", exc_info=_stop_validation_error())

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["type"] == "ValidationError"
    assert line["error"]["message"] == "latitude: float_parsing"
    assert "ValidationError" in line["error"]["stack_trace"]
    assert "Traceback" in line["error"]["stack_trace"]
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_a_validation_error_as_the_cause_when_logged_then_no_line_quotes_its_input(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        raise RuntimeError(f"bad stop: {PERSONAL_INPUT}") from _stop_validation_error()
    except RuntimeError:
        logging.getLogger(LOGGER).exception("Solve rejected")

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["type"] == "RuntimeError"
    assert line["error"]["message"] == "latitude: float_parsing"
    assert "ValidationError" in line["error"]["stack_trace"]
    assert "RuntimeError" in line["error"]["stack_trace"]
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_a_validation_error_inside_an_exception_group_when_logged_then_no_line_quotes_it(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        raise ExceptionGroup("solve failed", [ExceptionGroup("lane", [_stop_validation_error()])])
    except ExceptionGroup:
        logging.getLogger(LOGGER).exception("Solve rejected")

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["type"] == "ExceptionGroup"
    assert line["error"]["message"] == "latitude: float_parsing"
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


@pytest.mark.parametrize("log_format", ["json", "console"])
def test_given_a_member_raised_out_of_its_group_when_logged_then_the_line_is_written(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, log_format: str
) -> None:
    # Raising a member inside `except ExceptionGroup` makes the group its context, while the group
    # still holds it: a cycle the standard traceback walks once.
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", log_format)
    create_app()

    try:
        try:
            raise ExceptionGroup("lane", [RuntimeError("solver crashed")])
        except ExceptionGroup as group:
            raise group.exceptions[0]  # noqa: B904 - the idiom whose cycle this test covers
    except RuntimeError:
        logging.getLogger(LOGGER).exception("Solve failed")

    assert "Solve failed" in capsys.readouterr().out


class _Stops(BaseModel):
    stops: dict[str, float]


def test_given_a_validation_error_at_a_dict_key_when_logged_then_the_key_is_not_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        _Stops.model_validate({"stops": {PERSONAL_INPUT: "x"}})
    except ValidationError:
        logging.getLogger(LOGGER).exception("Solve rejected")

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["message"].endswith(": float_parsing")
    assert line["error"]["message"].startswith("stops.")
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


class _StrictStop(BaseModel):
    model_config = ConfigDict(extra="forbid")

    latitude: float


@validate_call
def _accept_latitude(latitude: float) -> float:
    return latitude


def _validate_model_with_unknown_key() -> None:
    _StrictStop.model_validate({"latitude": 31.25, UNKNOWN_KEY: PHONE})


def _call_with_unknown_keyword() -> None:
    _accept_latitude(latitude=31.25, **{UNKNOWN_KEY: PHONE})


@pytest.mark.parametrize(
    ("send", "written"),
    [
        (_validate_model_with_unknown_key, "*: extra_forbidden"),
        (_call_with_unknown_keyword, "*: unexpected_keyword_argument"),
    ],
)
def test_given_an_unknown_key_when_its_validation_error_is_logged_then_the_key_is_not_written(
    capsys: pytest.CaptureFixture[str], send: Callable[[], None], written: str
) -> None:
    create_app()

    try:
        send()
    except ValidationError:
        logging.getLogger(LOGGER).exception("Solve rejected")

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["message"] == written
    for text in (captured.out, captured.err):
        assert "Dana" not in text
        assert PHONE not in text


def test_given_a_dict_key_in_another_script_when_logged_then_the_key_is_not_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        _Stops.model_validate({"stops": {HEBREW_KEY: "x"}})
    except ValidationError:
        logging.getLogger(LOGGER).exception("Solve rejected")

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["error"]["message"] == "stops.*: float_parsing"
    assert HEBREW_KEY not in json.dumps(line, ensure_ascii=False) + captured.err


def test_given_a_validation_error_as_a_field_when_logged_then_it_is_written_by_its_locations(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).warning(
        "Solve rejected",
        reason=_stop_validation_error(),
        others={"stops": [_stop_validation_error()]},
    )

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["reason"]["type"] == "ValidationError"
    assert line["reason"]["message"] == "latitude: float_parsing"
    assert line["others"]["stops"][0]["message"] == "latitude: float_parsing"
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


@pytest.mark.parametrize("container", [set, frozenset])
def test_given_a_validation_error_in_a_set_when_logged_then_it_is_written_by_its_locations(
    capsys: pytest.CaptureFixture[str],
    container: Callable[[list[object]], object],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).warning(
        "Solves rejected", reasons=container([_stop_validation_error()]), stops=container([7])
    )

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["reasons"] == repr(container(["latitude: float_parsing"]))
    assert line["stops"] == repr(container([7]))
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


@pytest.mark.parametrize("log_format", ["json", "console"])
def test_given_a_validation_error_as_a_dict_key_when_logged_then_it_is_written_by_its_locations(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, log_format: str
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", log_format)
    create_app()

    structlog.stdlib.get_logger(LOGGER).warning(
        "Solves rejected",
        counts=Counter([_stop_validation_error()]),
        places={("first", _stop_validation_error()): 1},
    )
    logging.getLogger(LOGGER).warning({_stop_validation_error(): 1})
    logging.getLogger(LOGGER).warning("Solves rejected: %s", [{_stop_validation_error(): 1}])
    # logging takes a dict that is the only argument as the arguments themselves.
    logging.getLogger(LOGGER).warning("Solves rejected: %s", {_stop_validation_error(): 1})

    captured = capsys.readouterr()
    assert captured.out.count("latitude: float_parsing") == 5
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


@pytest.mark.parametrize("log_format", ["json", "console"])
def test_given_a_list_that_holds_itself_and_a_validation_error_when_logged_then_no_input_is_quoted(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, log_format: str
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", log_format)
    create_app()
    reasons: list[object] = [_stop_validation_error()]
    reasons.append(reasons)

    logging.getLogger(LOGGER).warning("Solves rejected: %s", reasons)
    structlog.stdlib.get_logger(LOGGER).warning("Solves rejected", reasons=reasons)

    captured = capsys.readouterr()
    assert "Solves rejected: ['latitude: float_parsing', '...']" in captured.out
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


class _HiddenDict(dict[str, str]):
    """A dict that keeps its values out of its own text."""

    def __repr__(self) -> str:
        return "_HiddenDict(hidden)"


def test_given_a_dict_with_no_error_in_it_when_logged_then_it_is_written_by_its_own_text(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    logging.getLogger(LOGGER).warning("Contact: %s", [_HiddenDict(phone=PHONE)])

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["message"] == "Contact: [_HiddenDict(hidden)]"


@pytest.mark.parametrize("as_dict", [False, True])
def test_given_a_librarys_record_with_structlogs_mark_when_logged_then_its_input_is_still_hidden(
    capsys: pytest.CaptureFixture[str], as_dict: bool
) -> None:
    create_app()
    error = _stop_validation_error()

    logging.getLogger(LOGGER).warning(
        {"reason": error} if as_dict else error, extra={"_logger": "a library's"}
    )

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert "latitude: float_parsing" in line["message"]
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_the_console_format_when_a_validation_error_is_a_field_then_it_quotes_no_input(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "console")
    create_app()
    log = structlog.stdlib.get_logger(LOGGER)

    log.warning(
        "Solve rejected",
        reason=_stop_validation_error(),
        others={"stops": [_stop_validation_error()]},
    )
    log.warning("Solve rejected: %s", _stop_validation_error())

    captured = capsys.readouterr()
    assert captured.out.count("latitude: float_parsing") == 3
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_a_validation_error_as_the_event_when_logged_then_the_message_is_its_locations(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    # structlog's types want text: an exception as the event is the misuse this test covers.
    structlog.stdlib.get_logger(LOGGER).warning(_stop_validation_error())  # type: ignore[arg-type]

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["message"] == "latitude: float_parsing"


def _log_as_argument(log: logging.Logger, error: ValidationError) -> None:
    log.warning("Solve rejected: %s", error)


def _log_as_message(log: logging.Logger, error: ValidationError) -> None:
    log.warning(error)


def _log_inside_list_argument(log: logging.Logger, error: ValidationError) -> None:
    log.warning("Solves rejected: %s", [error])


def _log_inside_dict_message(log: logging.Logger, error: ValidationError) -> None:
    log.warning({"reason": error})


@pytest.mark.parametrize(
    ("log_it", "written"),
    [
        (_log_as_argument, "Solve rejected: latitude: float_parsing"),
        (_log_as_message, "latitude: float_parsing"),
        (_log_inside_list_argument, "Solves rejected: ['latitude: float_parsing']"),
        (_log_inside_dict_message, "{'reason': 'latitude: float_parsing'}"),
    ],
)
def test_given_a_validation_error_in_a_message_when_logged_then_it_is_written_by_its_locations(
    capsys: pytest.CaptureFixture[str],
    log_it: Callable[[logging.Logger, ValidationError], None],
    written: str,
) -> None:
    create_app()

    log_it(logging.getLogger(LOGGER), _stop_validation_error())

    captured = capsys.readouterr()
    (line,) = parse_json_lines(captured.out)
    assert line["message"] == written
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


class _OddError(Exception):
    """An exception whose errors() can't be called as Pydantic's is."""

    def errors(self, which: int) -> list[object]:
        return [which]


def test_given_an_argument_whose_errors_cant_be_read_when_logged_then_its_line_is_written(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    logging.getLogger(LOGGER).warning("Solve failed: %s", _OddError("solver crashed"))

    (line,) = parse_json_lines(capsys.readouterr().out)
    assert line["message"] == "Solve failed: _OddError"


def test_given_the_console_format_when_a_validation_error_is_logged_then_it_quotes_no_input(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "console")
    create_app()

    structlog.stdlib.get_logger(LOGGER).error("Solve rejected", exc_info=_stop_validation_error())

    captured = capsys.readouterr()
    assert "ValidationError" in captured.out
    for text in (captured.out, captured.err):
        assert "Dana Cohen" not in text
        assert PHONE not in text


def test_given_the_console_format_when_an_endpoint_crashes_then_no_local_variable_is_written(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "console")
    app = create_app()

    def leaks() -> None:
        phone = PHONE
        raise RuntimeError(f"solver crashed on a number {len(phone)} digits long")

    app.add_api_route("/v1/leaks", leaks)

    call_as_uvicorn(app, "/v1/leaks", [(b"traceparent", TRACEPARENT.encode("ascii"))])

    captured = capsys.readouterr()
    assert "solver crashed" in captured.out
    for text in (captured.out, captured.err):
        assert PHONE not in text


def test_given_the_local_run_when_a_request_is_logged_then_console_is_text_and_file_is_json(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    log_file = tmp_path / "optimizer.log"
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "console")
    monkeypatch.setenv("DISPATCHFLOW_LOG_FILE", str(log_file))

    TestClient(create_app()).get("/v1/unknown", headers={"traceparent": TRACEPARENT})

    (console,) = [text for text in capsys.readouterr().out.splitlines() if REQUEST_HANDLED in text]
    assert not console.startswith("{")
    assert TRACE_ID in console
    (line,) = [
        line
        for line in parse_json_lines(log_file.read_text("utf-8"))
        if line["message"] == REQUEST_HANDLED
    ]
    assert line["traceId"] == TRACE_ID


def test_given_the_setup_run_twice_when_a_line_is_logged_then_it_is_written_once(
    capsys: pytest.CaptureFixture[str], monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    log_file = tmp_path / "optimizer.log"
    monkeypatch.setenv("DISPATCHFLOW_LOG_FILE", str(log_file))
    create_app()
    create_app()

    logging.getLogger(LOGGER).info("Solving")

    assert [line["message"] for line in parse_json_lines(capsys.readouterr().out)] == ["Solving"]
    assert [line["message"] for line in parse_json_lines(log_file.read_text("utf-8"))] == [
        "Solving"
    ]


def test_given_a_log_file_in_a_missing_folder_when_the_service_starts_then_it_fails(
    monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FILE", str(tmp_path / "missing" / "optimizer.log"))

    with pytest.raises(OSError):
        create_app()


def test_given_a_format_the_service_doesnt_know_when_it_starts_then_it_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "xml")

    with pytest.raises(ValidationError):
        create_app()


@pytest.mark.parametrize(
    "setting", ["DISPATCHFLOW_LOG_FORMAT", "DISPATCHFLOW_LOG_FILE", "DISPATCHFLOW_LOG_LEVEL"]
)
def test_given_an_empty_setting_when_the_settings_load_then_it_reads_as_unset(
    monkeypatch: pytest.MonkeyPatch, setting: str
) -> None:
    # A variable set to nothing, as KEY= in a shell or a Compose file sets it.
    monkeypatch.setenv(setting, "")

    settings = LogSettings()

    assert (settings.format, settings.file, settings.level) == (LogFormat.JSON, None, LogLevel.INFO)


def test_given_a_dotenv_file_in_the_working_directory_when_the_settings_load_then_it_is_ignored(
    monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    # Settings come from the environment alone (NFR-03): a stray .env changes nothing.
    (tmp_path / ".env").write_text(
        "DISPATCHFLOW_LOG_FORMAT=console\nDISPATCHFLOW_LOG_LEVEL=DEBUG\n", "utf-8"
    )
    monkeypatch.chdir(tmp_path)

    settings = LogSettings()

    assert settings.format is LogFormat.JSON
    assert settings.level is LogLevel.INFO
