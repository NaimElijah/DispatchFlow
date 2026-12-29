"""Caps a request's body, so one caller can't fill the service's memory (#156, #177).

The contract caps the orders and vehicles but not the matrix or the other lists, and a server reads
a whole body before it can check any of them. FastAPI's own `max_body_size` is not used: when a
request declares its length, it replaces the contract's `Problem` with a plain-text 413 that
carries no trace ID.
"""

from http import HTTPStatus
from typing import Final

from starlette.exceptions import HTTPException
from starlette.types import ASGIApp, Message, Receive, Scope, Send

MAX_BODY_BYTES: Final = 2 * 1024 * 1024
"""2 MiB: over twice the largest day's body. Its two matrices of 256 locations, OSRM's table limit
in the development stack, take 0.7 MB in base64, and 200 orders well under 0.1 MB."""


class BodyLimitMiddleware:
    """Refuses a body at the first bytes past `MAX_BODY_BYTES`, whether or not it declares a length.

    It raises where the route reads the body, so the app's own handler answers the 413 as a
    Problem, and a request whose body no route reads keeps its 404 or 405. Add it inside the trace
    middleware, so the answer is logged and carries the trace ID.
    """

    def __init__(self, app: ASGIApp) -> None:
        """Wraps the application.

        Args:
            app: The ASGI application whose requests are capped.
        """
        self._app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        """Answers one ASGI call, counting only an HTTP request's body.

        Raises:
            HTTPException: from the app's own read, with 413, once the body passes the cap.
        """
        if scope["type"] != "http":
            await self._app(scope, receive, send)
            return
        read = 0

        async def receive_within_cap() -> Message:
            nonlocal read
            message = await receive()
            read += len(message.get("body", b""))
            if read > MAX_BODY_BYTES:
                raise HTTPException(HTTPStatus.CONTENT_TOO_LARGE)
            return message

        await self._app(scope, receive_within_cap, send)
