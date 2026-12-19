"""Calls an application the way uvicorn's HTTP protocol does, without a socket."""

import asyncio
import logging
from http import HTTPStatus

from fastapi import FastAPI
from httpx2 import ASGITransport, AsyncClient
from starlette.types import ASGIApp, Message, Scope

from tests.adapters.inbound.http.clients import PATIENCE_SECONDS

CRASH_MESSAGE = "Exception in ASGI application\n"


def call_as_uvicorn(
    app: ASGIApp,
    path: str,
    headers: list[tuple[bytes, bytes]],
    *,
    method: str = "GET",
    body: bytes = b"",
    once_ready: bool = False,
) -> None:
    """Sends one request in one task and logs what the app raises, as uvicorn's ``run_asgi`` does.

    uvicorn writes its crash line after the app has returned, in the request's own task, so the
    line sees whatever the app bound to that task's context.

    ``once_ready`` runs the app's lifespan around the request, and waits for its solver worker.
    """
    scope: Scope = {
        "type": "http",
        "asgi": {"version": "3.0"},
        "http_version": "1.1",
        "method": method,
        "scheme": "http",
        "path": path,
        "raw_path": path.encode("ascii"),
        "query_string": b"",
        "root_path": "",
        "headers": headers,
        "client": ("127.0.0.1", 5000),
        "server": ("127.0.0.1", 8000),
    }

    async def receive() -> Message:
        return {"type": "http.request", "body": body, "more_body": False}

    async def send(_: Message) -> None:
        return None

    async def run_asgi() -> None:
        try:
            await app(scope, receive, send)
        # uvicorn's own catch, copied so the test logs what uvicorn would.
        except BaseException as exc:
            logging.getLogger("uvicorn.error").error(CRASH_MESSAGE, exc_info=exc)

    async def within_lifespan() -> None:
        assert isinstance(app, FastAPI)
        async with app.router.lifespan_context(app):
            transport = ASGITransport(app=app)
            async with AsyncClient(transport=transport, base_url="http://test") as client:
                async with asyncio.timeout(PATIENCE_SECONDS):
                    while (await client.get("/health/readiness")).status_code != HTTPStatus.OK:
                        await asyncio.sleep(0)
            await asyncio.create_task(run_asgi())

    asyncio.run(within_lifespan() if once_ready else run_asgi())
