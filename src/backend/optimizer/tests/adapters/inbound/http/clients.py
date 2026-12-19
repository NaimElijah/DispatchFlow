"""A test client whose app has a loaded solver worker."""

import time
from collections.abc import Iterator
from contextlib import contextmanager

from fastapi.testclient import TestClient

from dispatchflow_optimizer.adapters.inbound.http.app import create_app
from dispatchflow_optimizer.adapters.inbound.worker.target import WorkerTarget
from tests.adapters.inbound.worker.targets import every_solver_worker

# Only a broken worker takes this long; a test that passes never waits for it.
PATIENCE_SECONDS = 60


@contextmanager
def loaded_client(target: WorkerTarget = every_solver_worker) -> Iterator[TestClient]:
    # The lifespan, which starts and stops the worker, runs only inside this block. The server's own
    # error is answered, not raised into the test: the test reads the answer.
    with TestClient(create_app(target), raise_server_exceptions=False) as client:
        wait_until_ready(client)
        yield client


def wait_until_ready(client: TestClient) -> None:
    deadline = time.monotonic() + PATIENCE_SECONDS
    while client.get("/health/readiness").status_code != 200:
        assert time.monotonic() < deadline, "the worker never loaded"
