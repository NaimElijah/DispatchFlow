"""The solver worker, driven over its pipe in a process of its own (ADR-051, ADR-199).

One test instead imports the worker's module, and checks what that loads.
"""

import multiprocessing
import subprocess
import sys
from collections.abc import Iterator
from contextlib import contextmanager
from multiprocessing.process import BaseProcess
from pathlib import Path

import pytest

from dispatchflow_optimizer.adapters.inbound.http.generated import models as api
from dispatchflow_optimizer.adapters.inbound.http.mapping import to_daily_request
from dispatchflow_optimizer.adapters.inbound.logs import LogFormat, LogLevel
from dispatchflow_optimizer.adapters.inbound.worker.messages import (
    Defect,
    Finished,
    Job,
    Ready,
    Refused,
    WorkerPipe,
)
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget, solver_worker
from dispatchflow_optimizer.application.outcomes import Failed, Solved
from dispatchflow_optimizer.application.ports import UnknownSolverError, UnsupportedBudgetError
from dispatchflow_optimizer.domain.errors import InvalidProblemError
from tests.adapters.inbound.http.lines import parse_json_lines
from tests.adapters.inbound.http.solve_bodies import daily_body, order
from tests.adapters.inbound.worker.targets import (
    BROKEN,
    CONSOLE_FILE,
    INTERRUPTED,
    TRACED,
    fake_solvers_worker,
    unloadable_worker,
    warning_worker,
)

# Only a broken worker takes this long; a test that passes never waits for it.
PATIENCE_SECONDS = 60
TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736"
OTHER_TRACE_ID = "0af7651916cd43dd8448eb211c80319c"


@contextmanager
def started(target: WorkerTarget) -> Iterator[tuple[WorkerPipe, BaseProcess]]:
    context = multiprocessing.get_context("spawn")
    ours, theirs = context.Pipe()
    process = context.Process(
        target=target, args=(theirs, LogFormat.JSON, LogLevel.INFO), daemon=True
    )
    process.start()
    theirs.close()
    try:
        yield ours, process
    finally:
        ours.close()
        process.kill()
        process.join()


def receive(connection: WorkerPipe) -> object:
    assert connection.poll(PATIENCE_SECONDS), "the worker sent nothing"
    return connection.recv()


def send_job_and_receive(
    connection: WorkerPipe,
    body: dict[str, object],
    trace_id: str = TRACE_ID,
) -> object:
    connection.send(Job(to_daily_request(api.DailyRequest.model_validate(body)), trace_id))
    return receive(connection)


@pytest.fixture(scope="module")
def real_worker_pipe() -> Iterator[WorkerPipe]:
    with started(solver_worker) as (connection, _):
        assert receive(connection) == Ready()
        yield connection


@pytest.fixture(scope="module")
def fake_worker_pipe() -> Iterator[WorkerPipe]:
    with started(fake_solvers_worker) as (connection, _):
        assert receive(connection) == Ready()
        yield connection


def test_given_a_loaded_worker_when_a_small_day_is_sent_then_it_answers_solved(
    real_worker_pipe: WorkerPipe,
) -> None:
    result = send_job_and_receive(real_worker_pipe, daily_body())

    assert isinstance(result, Finished)
    assert isinstance(result.outcome, Solved)
    assert result.outcome.solution.routes[0].stops == (0,)


@pytest.mark.parametrize(
    ("body", "error"),
    [
        pytest.param(daily_body(solver="gurobi"), UnknownSolverError, id="unknown solver"),
        pytest.param(
            daily_body(budget={"kind": "ITERATION_LIMIT", "iterations": 100}),
            UnsupportedBudgetError,
            id="unsupported budget",
        ),
        pytest.param(
            daily_body(orders=[order(locationIndex=99)]), InvalidProblemError, id="invalid problem"
        ),
    ],
)
def test_given_a_refused_request_when_sent_then_the_refusal_comes_back_and_the_next_job_is_solved(
    real_worker_pipe: WorkerPipe, body: dict[str, object], error: type[Exception]
) -> None:
    refused = send_job_and_receive(real_worker_pipe, body)

    assert isinstance(refused, Refused)
    assert type(refused.error) is error
    assert isinstance(send_job_and_receive(real_worker_pipe, daily_body()), Finished)


def test_given_a_solver_that_raises_when_run_then_only_the_errors_type_comes_back(
    fake_worker_pipe: WorkerPipe,
) -> None:
    # NFR-19: the message may quote the problem, so it never leaves the worker.
    assert send_job_and_receive(fake_worker_pipe, daily_body(solver=BROKEN)) == Defect(
        "RuntimeError"
    )


def test_given_two_jobs_when_run_then_each_runs_under_its_own_trace_id(
    fake_worker_pipe: WorkerPipe,
) -> None:
    assert [
        _failure_message(
            send_job_and_receive(fake_worker_pipe, daily_body(solver=TRACED), trace_id)
        )
        for trace_id in (TRACE_ID, OTHER_TRACE_ID)
    ] == [TRACE_ID, OTHER_TRACE_ID]


def test_given_ctrl_c_while_a_job_runs_when_the_signal_arrives_then_the_job_still_ends(
    fake_worker_pipe: WorkerPipe,
) -> None:
    # A terminal sends Ctrl+C to both processes; the HTTP process decides when the worker stops.
    assert (
        _failure_message(send_job_and_receive(fake_worker_pipe, daily_body(solver=INTERRUPTED)))
        == "still running"
    )


def test_given_a_worker_that_cannot_load_when_started_then_it_ends_without_reporting_ready() -> (
    None
):
    with started(unloadable_worker) as (connection, process):
        with pytest.raises(EOFError):
            receive(connection)
        process.join(PATIENCE_SECONDS)

        assert process.exitcode == 1


def test_given_solvers_that_warn_as_they_load_when_started_then_the_warning_is_a_json_line(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    console = tmp_path / "console"
    monkeypatch.setenv(CONSOLE_FILE, str(console))

    with started(warning_worker) as (connection, _):
        assert receive(connection) == Ready()

        # The worker's logging was set up before its solvers loaded, so it took the warning.
        (line,) = parse_json_lines(console.read_text(encoding="utf-8"))
        assert line["log"] == {"level": "WARN", "logger": "py.warnings"}


def test_given_an_idle_worker_when_the_http_process_closes_the_pipe_then_it_ends() -> None:
    with started(fake_solvers_worker) as (connection, process):
        assert receive(connection) == Ready()
        connection.close()
        process.join(PATIENCE_SECONDS)

        assert process.exitcode == 0


def test_given_the_workers_module_when_imported_then_no_web_framework_and_no_solver_is_loaded() -> (
    None
):
    # OR-Tools waits until the logging is set up, so a warning it raises as it loads is a log line.
    heavy = ("fastapi", "pydantic", "pydantic_settings", "starlette", "uvicorn", "ortools")
    script = (
        "import sys; import dispatchflow_optimizer.adapters.inbound.worker.target; "
        f"print([name for name in {heavy} if name in sys.modules])"
    )

    result = subprocess.run(
        [sys.executable, "-I", "-c", script], capture_output=True, text=True, check=True
    )

    assert result.stdout.strip() == "[]"


def _failure_message(result: object) -> str:
    assert isinstance(result, Finished)
    assert isinstance(result.outcome, Failed)
    return result.outcome.error
