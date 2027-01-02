"""Request bodies for `POST /v1/solve`, as the core would send them (optimization-api/v1).

The default day: one depot at location 0, open 06:00 to 20:00; one vehicle on driver 0, whose
shift runs 07:00 to 16:00, with a 15-minute departure allowance; one order at location 1, 600
seconds out and 700 back, wanted 08:00 to 10:00 with two minutes of service. Travel takes the
off-peak factor 1 and a 10% buffer, so the legs are 660 and 770 buffered seconds.
"""

import base64
import copy
from collections.abc import Sequence
from typing import Any, Final

import numpy as np

NO_ROAD: Final = -1
DURATIONS: Final = [[0, 600, 900], [700, 0, 400], [900, 400, 0]]
DISTANCES: Final = [[0, 6_000, 9_000], [7_000, 0, 4_000], [9_000, 4_000, 0]]
SHIFT_START: Final = 25_200
DEPARTURE_ALLOWANCE: Final = 900
SEED: Final = 7
"""The fake solver's seed (`tests/application/fakes.py`), so either solver takes these bodies."""


def encode_matrix(rows: Sequence[Sequence[int]]) -> str:
    """Returns the rows as the contract encodes them: little-endian int32 in base64 (ADR-052)."""
    return base64.b64encode(np.array(rows, dtype="<i4").tobytes()).decode("ascii")


def order(**overrides: object) -> dict[str, object]:
    return {
        "locationIndex": 1,
        "weightKilograms": 2.5,
        "volumeLitres": 4.0,
        "serviceSeconds": 120,
        "windowStart": 28_800,
        "windowEnd": 36_000,
        "priority": 2,
        "leaveAtDoor": False,
        "outsideServiceArea": False,
        **overrides,
    }


def vehicle(**overrides: object) -> dict[str, object]:
    return {
        "startDepotIndex": 0,
        "endDepotIndex": 0,
        "weightCapacityKilograms": 500.0,
        "volumeCapacityLitres": 2_000.0,
        "driverIndex": 0,
        **overrides,
    }


def with_value_at(body: dict[str, Any], path: Sequence[str | int], value: object) -> dict[str, Any]:
    """Returns a copy of the body with the value at `path` replaced, or added under its last key."""
    changed = copy.deepcopy(body)
    parent: Any = changed
    for step in path[:-1]:
        parent = parent[step]
    parent[path[-1]] = value
    return changed


def daily_body(
    *,
    orders: list[dict[str, object]] | None = None,
    depots: list[dict[str, object]] | None = None,
    vehicles: list[dict[str, object]] | None = None,
    drivers: int = 1,
    durations: Sequence[Sequence[int]] = DURATIONS,
    distances: Sequence[Sequence[int]] = DISTANCES,
    solver: str = "ortools",
    budget: dict[str, object] | None = None,
) -> dict[str, Any]:
    """Returns a daily solve's request body, as JSON.

    Each argument replaces the default day's part, but for an empty `depots`, which keeps the
    default one. `drivers` is how many drivers work the default shift.
    """
    return {
        "solver": solver,
        "seed": SEED,
        "budget": budget or {"kind": "SOLUTION_LIMIT", "solutions": 1},
        "inputs": {
            "matrix": {
                "locationCount": len(durations),
                "durations": encode_matrix(durations),
                "distances": encode_matrix(distances),
            },
            "orders": [order()] if orders is None else orders,
            "depots": depots
            or [{"locationIndex": 0, "hours": {"opens": 21_600, "closes": 72_000}}],
            "vehicles": [vehicle()] if vehicles is None else vehicles,
            "drivers": [{"shiftStart": SHIFT_START, "shiftEnd": 57_600}] * drivers,
            "orderIndexesRemovedByDispatcher": [],
            "travel": {"buckets": [], "offPeakFactor": 1.0, "bufferFraction": 0.1},
            "dayLengthSeconds": 86_400,
            "fixedVehicleCostSeconds": 1_800,
            "doorWindowRate": 2.0,
            "breaksReserved": False,
            "departureAllowanceSeconds": DEPARTURE_ALLOWANCE,
        },
    }
