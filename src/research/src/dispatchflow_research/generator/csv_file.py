"""Writes a synthetic day's orders as a CSV file the core's import reads (FR-45, ARD Table A.1).

The columns are Table A.1's twelve headers, in its order, which the importer takes as English
aliases. The six optional columns Table A.1 lacks aren't written. Dates are written `10/11/2026`
and times `08:00`, as Table A.1 shows them. `door` is always `no`: the generator draws no
leave-at-door order, and the Alpha's solve keeps every window hard, door ones too (ADR-188). The
file is UTF-8 with a byte-order mark, which the importer skips and Excel needs to show Hebrew.

A priority of 3 may be written blank, which the importer reads as 3 (BR-53), so a file can show both
ways of giving the default.
"""

import csv
from collections.abc import Collection
from pathlib import Path
from typing import Final

from dispatchflow_research.generator.day import SyntheticDay, SyntheticOrder

TABLE_A1_COLUMNS: Final = (
    "ref",
    "name",
    "address",
    "phone",
    "date",
    "from",
    "to",
    "kg",
    "litres",
    "min",
    "pri",
    "door",
)
DATE_FORMAT: Final = "%d/%m/%Y"
TIME_FORMAT: Final = "%H:%M"
NOT_AT_DOOR: Final = "no"
ENCODING: Final = "utf-8-sig"
DEFAULT_PRIORITY: Final = 3
"""The priority a blank cell means (BR-53)."""


def write_csv(day: SyntheticDay, path: Path, *, blank_priorities: Collection[str] = ()) -> None:
    """Writes the day's orders, one row each after the header, replacing any file at the path.

    Args:
        day: The day whose orders are written.
        path: The file to write.
        blank_priorities: The references of orders whose priority cell is left blank.

    Raises:
        ValueError: When a blank priority's order isn't in the day or its priority isn't 3, since
            the importer would then read a priority the order doesn't have.
        OSError: When the file can't be written.
    """
    priorities = {order.reference: order.priority for order in day.orders}
    for reference in blank_priorities:
        if priorities.get(reference) != DEFAULT_PRIORITY:
            raise ValueError(f"{reference} is no order of priority {DEFAULT_PRIORITY} in the day")
    with path.open("w", encoding=ENCODING, newline="") as file:
        writer = csv.writer(file)
        writer.writerow(TABLE_A1_COLUMNS)
        writer.writerows(
            _to_csv_row(day, order, blank_priority=order.reference in blank_priorities)
            for order in day.orders
        )


def _to_csv_row(
    day: SyntheticDay, order: SyntheticOrder, *, blank_priority: bool
) -> tuple[str, ...]:
    return (
        order.reference,
        order.customer_name,
        order.address.text,
        order.phone,
        day.date.strftime(DATE_FORMAT),
        order.window_start.strftime(TIME_FORMAT),
        order.window_end.strftime(TIME_FORMAT),
        str(order.weight_kg),
        str(order.volume_l),
        str(order.service_minutes),
        "" if blank_priority else str(order.priority),
        NOT_AT_DOOR,
    )
