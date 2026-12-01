import logging
import logging.config
import re
from pathlib import Path

import pytest
import structlog
import uvicorn.config
from fastapi.testclient import TestClient
from pydantic import ValidationError

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.adapters.inbound.http.logs import LogFormat, LogSettings
from tests.adapters.inbound.http.lines import REQUEST_HANDLED, json_lines

TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
TRACEPARENT = f"00-{TRACE_ID}-00f067aa0ba902b7-01"
LOGGER = "dispatchflow_optimizer.tests"


def test_given_uvicorns_own_logger_when_it_writes_then_its_line_is_json(
    capsys: pytest.CaptureFixture[str],
) -> None:
    # uvicorn's command line applies its own configuration before it calls the factory.
    logging.config.dictConfig(uvicorn.config.LOGGING_CONFIG)
    create_app()

    logging.getLogger("uvicorn.error").info("Started server process [%d]", 42)

    captured = capsys.readouterr()
    (line,) = json_lines(captured.out)
    assert line["message"] == "Started server process [42]"
    assert line["log"] == {"level": "INFO", "logger": "uvicorn.error"}
    assert captured.err == ""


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

    lines = json_lines(capsys.readouterr().out)
    if written is None:
        assert lines == []
        return
    (line,) = lines
    assert re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d+Z", line["@timestamp"])
    assert line["log"] == {"level": written, "logger": LOGGER}
    assert line["message"] == "Solve ran past its limit"
    assert line["service"] == {"name": "dispatchflow-optimizer"}
    assert line["ecs"] == {"version": "8.11"}


def test_given_a_dotted_field_when_logged_then_it_nests_as_in_the_core(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    structlog.stdlib.get_logger(LOGGER).info("Solved", **{"solve.stops": 3, "solve.routes": 1})

    (line,) = json_lines(capsys.readouterr().out)
    assert line["solve"] == {"stops": 3, "routes": 1}


def test_given_an_exception_when_logged_then_its_line_carries_its_type_message_and_stack_trace(
    capsys: pytest.CaptureFixture[str],
) -> None:
    create_app()

    try:
        raise ValueError("no vehicle fits")
    except ValueError:
        logging.getLogger(LOGGER).exception("Solve failed")

    (line,) = json_lines(capsys.readouterr().out)
    assert line["error"]["type"] == "ValueError"
    assert line["error"]["message"] == "no vehicle fits"
    assert "Traceback" in line["error"]["stack_trace"]
    assert line["log"]["level"] == "ERROR"
    assert "exc_info" not in line
    assert "exception" not in line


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
        for line in json_lines(log_file.read_text("utf-8"))
        if line["message"] == REQUEST_HANDLED
    ]
    assert line["traceId"] == TRACE_ID


def test_given_a_format_the_service_doesnt_know_when_it_starts_then_it_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setenv("DISPATCHFLOW_LOG_FORMAT", "xml")

    with pytest.raises(ValidationError):
        create_app()


def test_given_a_dotenv_file_in_the_working_directory_when_the_settings_load_then_it_is_ignored(
    monkeypatch: pytest.MonkeyPatch, tmp_path: Path
) -> None:
    # Settings come from the environment alone (NFR-03): a stray .env changes nothing.
    (tmp_path / ".env").write_text("DISPATCHFLOW_LOG_FORMAT=console\n", "utf-8")
    monkeypatch.chdir(tmp_path)

    assert LogSettings().format is LogFormat.JSON
