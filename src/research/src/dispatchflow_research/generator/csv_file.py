"""Writes a synthetic day's orders as a CSV file the core's import reads (FR-45, ARD Table A.1).

The columns are Table A.1's twelve headers, in its order, which the importer takes as English
aliases (#141). The six optional columns Table A.1 lacks aren't written. Dates are written
`10/11/2026` and times `08:00`, as Table A.1 shows them. `door` is always `no`: every window is hard
in the Alpha's solve, and no Alpha screen makes a leave-at-door order. The file is UTF-8 with a
byte-order mark, which the importer skips and Excel needs to show Hebrew.
"""

import csv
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


def write_csv(day: SyntheticDay, path: Path) -> None:
    """Writes the day's orders, one row each after the header, replacing any file at the path.

    Raises:
        OSError: When the file can't be written.
    """
    with path.open("w", encoding=ENCODING, newline="") as file:
        writer = csv.writer(file)
        writer.writerow(TABLE_A1_COLUMNS)
        writer.writerows(_row(day, order) for order in day.orders)


def _row(day: SyntheticDay, order: SyntheticOrder) -> tuple[str, ...]:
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
        str(order.priority),
        NOT_AT_DOOR,
    )
