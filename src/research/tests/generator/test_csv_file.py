"""`write_csv` writes a day's orders in Table A.1's CSV format, blanking a priority 3 if asked."""

import csv
from dataclasses import replace
from datetime import date, time
from decimal import Decimal
from pathlib import Path

import pytest

from dispatchflow_research.generator.addresses import Address
from dispatchflow_research.generator.csv_file import TABLE_A1_COLUMNS, write_csv
from dispatchflow_research.generator.day import SyntheticDay, SyntheticDepot, SyntheticOrder

ORDER = SyntheticOrder(
    reference="SYN-7-0001",
    customer_name="נועה כהן",
    address=Address(text="ביאליק 5, באר שבע", longitude=34.79, latitude=31.25),
    phone="050-0012345",
    window_start=time(8, 0),
    window_end=time(12, 0),
    weight_kg=Decimal("12.5"),
    volume_l=Decimal("30.25"),
    service_minutes=5,
    priority=3,
)
DEPOT = SyntheticDepot("Depot", Address(text="הרצל 1, באר שבע", longitude=34.80, latitude=31.24))
DAY = SyntheticDay(date=date(2026, 11, 10), orders=(ORDER,), depot=DEPOT, vehicles=(), drivers=())


def read_rows(path: Path) -> list[list[str]]:
    with path.open(encoding="utf-8-sig", newline="") as file:
        return list(csv.reader(file))


def test_given_a_day_when_written_then_the_header_is_table_a1s_headers_in_order(
    tmp_path: Path,
) -> None:
    path = tmp_path / "day.csv"

    write_csv(DAY, path)

    assert read_rows(path)[0] == [
        "ref", "name", "address", "phone", "date", "from",
        "to", "kg", "litres", "min", "pri", "door",
    ]  # fmt: skip
    assert list(TABLE_A1_COLUMNS) == read_rows(path)[0]


def test_given_a_day_when_written_then_each_order_is_a_row_in_table_a1s_formats(
    tmp_path: Path,
) -> None:
    path = tmp_path / "day.csv"

    write_csv(DAY, path)

    assert read_rows(path)[1:] == [
        [
            "SYN-7-0001", "נועה כהן", "ביאליק 5, באר שבע", "050-0012345", "10/11/2026", "08:00",
            "12:00", "12.5", "30.25", "5", "3", "no",
        ],
    ]  # fmt: skip


def test_given_a_day_when_written_then_the_file_starts_with_a_utf8_byte_order_mark(
    tmp_path: Path,
) -> None:
    path = tmp_path / "day.csv"

    write_csv(DAY, path)

    assert path.read_bytes().startswith(b"\xef\xbb\xbf")


def test_given_a_day_of_three_orders_when_written_then_every_order_is_a_row_in_order(
    tmp_path: Path,
) -> None:
    path = tmp_path / "day.csv"
    references = ["SYN-7-0001", "SYN-7-0002", "SYN-7-0003"]
    orders = tuple(replace(ORDER, reference=reference) for reference in references)

    write_csv(replace(DAY, orders=orders), path)

    assert [row[0] for row in read_rows(path)[1:]] == references


def test_given_a_priority_3_order_named_blank_when_written_then_its_priority_cell_is_empty(
    tmp_path: Path,
) -> None:
    path = tmp_path / "day.csv"

    write_csv(DAY, path, blank_priorities={"SYN-7-0001"})

    assert read_rows(path)[1][TABLE_A1_COLUMNS.index("pri")] == ""


def test_given_a_blank_priority_on_an_order_not_of_priority_3_when_written_then_refused(
    tmp_path: Path,
) -> None:
    day = replace(DAY, orders=(replace(ORDER, priority=1),))

    with pytest.raises(ValueError, match="no order of priority 3"):
        write_csv(day, tmp_path / "day.csv", blank_priorities={"SYN-7-0001"})


def test_given_a_blank_priority_on_a_reference_not_in_the_day_when_written_then_refused(
    tmp_path: Path,
) -> None:
    with pytest.raises(ValueError, match="SYN-7-9999 is no order of priority 3"):
        write_csv(DAY, tmp_path / "day.csv", blank_priorities={"SYN-7-9999"})
