"""Reads what the service wrote to a captured stream, one JSON object per line."""

import json
from typing import Any

REQUEST_HANDLED = "Request handled"


def json_lines(text: str) -> list[dict[str, Any]]:
    """Parses every line of the captured text, failing the test on one that isn't JSON."""
    return [json.loads(line) for line in text.splitlines() if line.strip()]


def request_lines(text: str) -> list[dict[str, Any]]:
    """The access lines among the captured text's JSON lines."""
    return [line for line in json_lines(text) if line["message"] == REQUEST_HANDLED]
