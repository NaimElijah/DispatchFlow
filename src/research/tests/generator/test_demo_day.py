import csv
import json
from datetime import UTC, date, datetime, time
from decimal import Decimal
from pathlib import Path
from typing import Any

import pytest

from dispatchflow_research.generator.addresses import Address
from dispatchflow_research.generator.csv_file import ENCODING, TABLE_A1_COLUMNS
from dispatchflow_research.generator.demo_day import (
    DEMO_ORDERS,
    DEMO_VEHICLES,
    DRIVER_ACCOUNTS,
    FLEET_FILE,
    LOCATIONS_FILE,
    ORDERS_FILE,
    STUB_PREFIX,
    PastDateError,
    generate_demo_day,
    main,
    read_places,
    redate,
    refuse_a_past_date,
    tomorrow_in_israel,
)
from dispatchflow_research.generator.fake_esri import normalize

RESEARCH = Path(__file__).parents[2]
REPOSITORY = Path(__file__).parents[4]
COMMITTED = RESEARCH / "demo"
CORE_COPY = REPOSITORY / "src/backend/core/src/test/resources/import/demo-day.csv"
REGION = REPOSITORY / "infra/osrm/beer-sheva.geojson"
COMMITTED_MAPPINGS = REPOSITORY / "infra/deploy/wiremock/mappings/demo-day"
DEMO_DATE = date(2027, 3, 9)
OTHER_DATE = date(2027, 6, 15)
# 23:30 on 23 December 2026 in UTC is already 01:30 on the 24th in Israel.
LATE_EVENING_UTC = datetime(2026, 12, 23, 23, 30, tzinfo=UTC)


def committed_rows() -> list[dict[str, str]]:
    with (COMMITTED / ORDERS_FILE).open(encoding=ENCODING, newline="") as file:
        return list(csv.DictReader(file))


def committed_fleet() -> dict[str, Any]:
    fleet: dict[str, Any] = json.loads((COMMITTED / FLEET_FILE).read_text(encoding="utf-8"))
    return fleet


def addresses_in_be_er_sheva(count: int) -> list[Address]:
    return [
        Address(f"הרימון {n}, באר שבע", 34.75 + n / 10_000, 31.25 + n / 10_000)
        for n in range(1, count + 1)
    ]


def lines(path: Path) -> list[str]:
    return path.read_text(encoding=ENCODING).splitlines()


def test_given_the_demo_parameters_when_generated_then_60_orders_5_vehicles_and_one_depot() -> None:
    demo = generate_demo_day(addresses_in_be_er_sheva(DEMO_ORDERS + 10), DEMO_DATE)

    assert len(demo.day.orders) == 60 == DEMO_ORDERS
    assert len(demo.day.vehicles) == 5 == DEMO_VEHICLES
    assert len(demo.day.drivers) == 5
    assert {vehicle.start_depot for vehicle in demo.day.vehicles} == {demo.day.depot}
    assert {vehicle.end_depot for vehicle in demo.day.vehicles} == {demo.day.depot}
    assert demo.day.depot.address not in {order.address for order in demo.day.orders}


def test_given_the_demo_parameters_when_generated_then_the_load_needs_all_5_vehicles() -> None:
    day = generate_demo_day(addresses_in_be_er_sheva(DEMO_ORDERS + 10), DEMO_DATE).day
    weight = sum((order.weight_kg for order in day.orders), Decimal(0))
    volume = sum((order.volume_l for order in day.orders), Decimal(0))
    vehicle = day.vehicles[0]

    assert 4 * vehicle.capacity_kg < weight <= 5 * vehicle.capacity_kg
    assert 4 * vehicle.capacity_l < volume <= 5 * vehicle.capacity_l


def test_given_addresses_with_a_door_detail_or_sent_alike_when_generated_then_none_is_used() -> (
    None
):
    detailed = Address("הרימון 1, כניסה ב, באר שבע", 34.76, 31.26)
    alike = Address("הרימון 1 באר שבע", 34.77, 31.27)
    addresses = [*addresses_in_be_er_sheva(DEMO_ORDERS + 1), detailed, alike]

    used = {order.address for order in generate_demo_day(addresses, DEMO_DATE).day.orders}

    assert detailed not in used
    assert alike not in used


def test_given_the_committed_csv_when_read_then_its_header_is_table_a1s_headers() -> None:
    with (COMMITTED / ORDERS_FILE).open(encoding=ENCODING, newline="") as file:
        header = next(csv.reader(file))

    assert header == list(TABLE_A1_COLUMNS)


# The names #179 gives its tests run past the line length; they are kept as the issue states them.
def test_given_the_committed_csv_when_read_then_every_window_priority_weight_and_volume_is_valid() -> None:  # noqa: E501  # fmt: skip
    rows = committed_rows()
    shift = committed_fleet()["drivers"][0]["defaultShift"]
    shift_start, shift_end = time.fromisoformat(shift["start"]), time.fromisoformat(shift["end"])

    assert len(rows) == DEMO_ORDERS
    assert len({row["ref"] for row in rows}) == DEMO_ORDERS
    assert len({row["date"] for row in rows}) == 1
    for row in rows:
        start, end = time.fromisoformat(row["from"]), time.fromisoformat(row["to"])
        assert shift_start <= start < end <= shift_end
        assert row["pri"] == "" or 1 <= int(row["pri"]) <= 5
        for quantity in (Decimal(row["kg"]), Decimal(row["litres"])):
            assert quantity > 0
            assert quantity == quantity.quantize(Decimal("0.01"))
        assert row["door"] == "no"
    assert 0 < sum(row["pri"] == "" for row in rows) < DEMO_ORDERS // 10


def test_given_the_committed_csv_when_compared_then_the_cores_copy_is_identical() -> None:
    assert CORE_COPY.read_bytes() == (COMMITTED / ORDERS_FILE).read_bytes()


def test_given_the_committed_fleet_when_read_then_5_drivers_each_with_a_shift_and_a_vehicle() -> (
    None
):
    fleet = committed_fleet()
    vehicles = {vehicle["name"] for vehicle in fleet["vehicles"]}

    assert len(fleet["drivers"]) == 5
    assert [driver["account"] for driver in fleet["drivers"]] == list(DRIVER_ACCOUNTS)
    assert {driver["defaultVehicle"] for driver in fleet["drivers"]} == vehicles
    for driver in fleet["drivers"]:
        shift = driver["defaultShift"]
        assert time.fromisoformat(shift["start"]) < time.fromisoformat(shift["end"])
        assert driver["name"]
        assert driver["phone"]
    assert len(fleet["roster"]["entries"]) == 5
    assert (
        date.fromisoformat(fleet["roster"]["date"]).strftime("%d/%m/%Y")
        == (committed_rows()[0]["date"])
    )


def test_given_the_committed_fleet_when_read_then_its_load_needs_all_5_vehicles() -> None:
    vehicles = committed_fleet()["vehicles"]
    rows = committed_rows()
    weight = sum(Decimal(row["kg"]) for row in rows)
    volume = sum(Decimal(row["litres"]) for row in rows)
    capacity_kg = {vehicle["capacityKg"] for vehicle in vehicles}
    capacity_l = {vehicle["capacityLitres"] for vehicle in vehicles}

    assert len(vehicles) == 5
    assert len(capacity_kg) == len(capacity_l) == 1
    assert 4 * capacity_kg.pop() < weight <= 5 * min(v["capacityKg"] for v in vehicles)
    assert 4 * capacity_l.pop() < volume <= 5 * min(v["capacityLitres"] for v in vehicles)


def test_given_the_committed_day_when_read_then_every_point_lies_inside_the_osrm_extract() -> None:
    corners = json.loads(REGION.read_text(encoding="utf-8"))["geometry"]["coordinates"][0]
    west, east = min(c[0] for c in corners), max(c[0] for c in corners)
    south, north = min(c[1] for c in corners), max(c[1] for c in corners)
    depot = committed_fleet()["depot"]["location"]
    points = [(p.longitude, p.latitude) for p in read_places(COMMITTED)]

    assert len(corners) == 5  # a rectangle, closed: its bounds are the region
    for longitude, latitude in [*points, (depot["longitude"], depot["latitude"])]:
        assert west <= longitude <= east
        assert south <= latitude <= north


def test_given_the_committed_day_when_its_locations_are_read_then_one_per_row_in_its_order() -> (
    None
):
    places = read_places(COMMITTED)

    assert [place.address for place in places] == [row["address"] for row in committed_rows()]


def test_given_the_committed_day_and_its_own_date_when_re_dated_then_nothing_changes(
    tmp_path: Path,
) -> None:
    own = date.fromisoformat(committed_fleet()["roster"]["date"])

    redate(COMMITTED, tmp_path, own)

    for name in (ORDERS_FILE, FLEET_FILE, LOCATIONS_FILE):
        assert (tmp_path / name).read_bytes() == (COMMITTED / name).read_bytes()


def test_given_two_dates_when_the_day_is_re_dated_then_only_the_date_column_and_the_roster_date_differ(  # noqa: E501 (#179's name)
    tmp_path: Path,
) -> None:
    first, second = tmp_path / "first", tmp_path / "second"

    redate(COMMITTED, first, DEMO_DATE)
    redate(COMMITTED, second, OTHER_DATE)

    first_rows, second_rows = lines(first / ORDERS_FILE), lines(second / ORDERS_FILE)
    assert first_rows[0] == second_rows[0]
    assert all(
        a.replace("09/03/2027", "15/06/2027") == b
        for a, b in zip(first_rows[1:], second_rows[1:], strict=True)
    )
    assert all(",09/03/2027," in row for row in first_rows[1:])
    first_fleet = json.loads((first / FLEET_FILE).read_text(encoding="utf-8"))
    second_fleet = json.loads((second / FLEET_FILE).read_text(encoding="utf-8"))
    assert first_fleet["roster"].pop("date") == "2027-03-09"
    assert second_fleet["roster"].pop("date") == "2027-06-15"
    assert first_fleet == second_fleet
    assert (first / LOCATIONS_FILE).read_bytes() == (second / LOCATIONS_FILE).read_bytes()


def test_given_two_dates_when_the_day_is_re_dated_then_the_mappings_are_identical(
    tmp_path: Path,
) -> None:
    def stubs_for(day_date: date) -> dict[str, bytes]:
        mappings = tmp_path / f"mappings-{day_date}"
        main(
            [
                "--date",
                day_date.isoformat(),
                "--day",
                str(COMMITTED),
                "--out",
                str(tmp_path / f"day-{day_date}"),
                "--mappings",
                str(mappings),
            ],  # fmt: skip
            now=lambda: LATE_EVENING_UTC,
        )
        return {path.name: path.read_bytes() for path in sorted(mappings.iterdir())}

    first, second = stubs_for(DEMO_DATE), stubs_for(OTHER_DATE)

    assert len(first) == DEMO_ORDERS
    assert first == second


def test_given_the_committed_day_when_its_stubs_are_written_again_then_they_are_the_committed_ones(
    tmp_path: Path,
) -> None:
    main(
        [
            "--day",
            str(COMMITTED),
            "--out",
            str(tmp_path / "day"),
            "--mappings",
            str(tmp_path / "m"),
        ],
        now=lambda: LATE_EVENING_UTC,
    )

    committed = {p.name: p.read_bytes() for p in COMMITTED_MAPPINGS.glob(f"{STUB_PREFIX}-*.json")}
    written = {p.name: p.read_bytes() for p in (tmp_path / "m").iterdir()}
    assert written == committed


def test_given_no_date_when_generated_then_tomorrow_in_israel_is_used(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    out = tmp_path / "day"

    main(
        ["--day", str(COMMITTED), "--out", str(out), "--mappings", str(tmp_path / "m")],
        now=lambda: LATE_EVENING_UTC,
    )

    assert tomorrow_in_israel(LATE_EVENING_UTC) == date(2026, 12, 25)
    assert json.loads((out / FLEET_FILE).read_text(encoding="utf-8"))["roster"]["date"] == (
        "2026-12-25"
    )
    assert all(",25/12/2026," in row for row in lines(out / ORDERS_FILE)[1:])
    assert capsys.readouterr().out.startswith("wrote the demo day for 2026-12-25 to ")


def test_given_a_past_date_when_generated_then_it_is_refused(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    out = tmp_path / "day"

    with pytest.raises(SystemExit):
        main(
            ["--date", "2026-12-23", "--day", str(COMMITTED), "--out", str(out)],
            now=lambda: LATE_EVENING_UTC,
        )

    assert "2026-12-23 is in the past: today in Israel is 2026-12-24" in capsys.readouterr().err
    assert not out.exists()
    with pytest.raises(PastDateError):
        refuse_a_past_date(date(2026, 12, 23), LATE_EVENING_UTC)
    refuse_a_past_date(date(2026, 12, 24), LATE_EVENING_UTC)


def test_given_generate_without_an_extract_when_run_then_refused_naming_it(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        main(["--generate", "--out", str(tmp_path)], now=lambda: LATE_EVENING_UTC)

    assert "--generate needs --extract" in capsys.readouterr().err


def test_given_a_doubtful_address_when_the_command_runs_then_its_stub_alone_is_partial(
    tmp_path: Path,
) -> None:
    doubtful = committed_rows()[6]["address"]
    mappings = tmp_path / "m"

    main(
        [
            "--day",
            str(COMMITTED),
            "--out",
            str(tmp_path / "day"),
            "--mappings",
            str(mappings),
            "--doubtful",
            doubtful,
        ],  # fmt: skip
        now=lambda: LATE_EVENING_UTC,
    )

    kinds = {}
    for path in mappings.iterdir():
        stub = json.loads(path.read_text(encoding="utf-8"))
        text = stub["request"]["formParameters"]["SingleLine"]["equalTo"]
        kinds[text] = stub["response"]["jsonBody"]["candidates"][0]["attributes"]["Addr_type"]
    assert kinds.pop(normalize(doubtful)) == "StreetName"
    assert set(kinds.values()) == {"PointAddress"}
