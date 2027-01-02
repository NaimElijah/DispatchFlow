"""Reads what the service wrote to a captured stream, one JSON object per line."""

import json
from typing import Any

REQUEST_HANDLED = "Request handled"


def parse_json_lines(text: str) -> list[dict[str, Any]]:
    """Parses every line of the captured text, failing the test on one that isn't strict JSON."""
    return [
        json.loads(line, parse_constant=_refuse_non_json_constant)
        for line in text.splitlines()
        if line.strip()
    ]


def _refuse_non_json_constant(constant: str) -> object:
    # Python's json reads NaN and Infinity, which RFC 8259 and every strict parser refuse.
    raise ValueError(f"{constant} is not JSON")


def parse_request_lines(text: str) -> list[dict[str, Any]]:
    """Returns the access lines among the captured text's JSON lines."""
    return [line for line in parse_json_lines(text) if line["message"] == REQUEST_HANDLED]
