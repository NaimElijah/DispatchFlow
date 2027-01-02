"""The demo day's contents, and how its command generates it, re-dates it and replaces addresses.

Some tests compare the committed `demo/` files with files of the core and of `infra/`.
"""

import csv
import json
import os
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass, replace
from datetime import UTC, date, datetime, time
from decimal import Decimal
from pathlib import Path
from typing import Any

import pytest
from osmium.osm.mutable import Node

from dispatchflow_research.generator.addresses import BEER_SHEVA_BOX, Address, read_addresses
from dispatchflow_research.generator.csv_file import DATE_FORMAT, ENCODING, TABLE_A1_COLUMNS
from dispatchflow_research.generator.day import PHONE_RANGE
from dispatchflow_research.generator.demo_day import (
    BAD_ORDER,
    BAD_PRIORITY,
    DEMO_ORDERS,
    DEMO_VEHICLES,
    DEPOT_NAME,
    DRIVER_ACCOUNTS,
    FIX_FILE,
    FLEET_FILE,
    HEAVY_ORDER,
    LOCATIONS_FILE,
    MATRIX_FILE,
    ORDERS_FILE,
    STUB_PREFIX,
    TYPED_IN,
    TYPED_ORDER,
    copy_with_new_date,
    generate_demo_day,
    main,
    read_location_entries,
    read_places,
    replace_addresses,
    to_location_entries,
    write_demo_day,
)
from dispatchflow_research.generator.demo_day import DOUBTFUL as DOUBTFUL_KEY
from dispatchflow_research.generator.fake_esri import normalize_address
from tests.generator.extracts import address_tags, write_extract

RESEARCH = Path(__file__).parents[2]
REPOSITORY = Path(__file__).parents[4]
COMMITTED = RESEARCH / "demo"
CORE_COPY = REPOSITORY / "src/backend/core/src/test/resources/import/demo-day.csv"
SEEDED_ACCOUNTS = REPOSITORY / "src/backend/core/src/main/resources/seeded-accounts.properties"
REGION = REPOSITORY / "infra/osrm/beer-sheva.geojson"
COMMITTED_MAPPINGS = REPOSITORY / "infra/deploy/wiremock/mappings/demo-day"
DEMO_DATE = date(2027, 3, 9)
OTHER_DATE = date(2027, 6, 15)
# 23:30 on 23 December 2026 in UTC is already 01:30 on the 24th in Israel.
LATE_EVENING_UTC = datetime(2026, 12, 23, 23, 30, tzinfo=UTC)
HOUSES = 70
DOUBTFUL = "בית יד לבנים, באר שבע"
DOUBTFUL_AT = "31.2489,34.7921"
DOUBTFUL_PLACE = "31.2499,34.79866"
OTHER_PICK = "מרכז הנגב, באר שבע"
DEMO_PHONE = re.compile(r"050-00\d{5}")


def committed_rows() -> list[dict[str, str]]:
    return read_rows(COMMITTED / ORDERS_FILE)


def read_rows(path: Path) -> list[dict[str, str]]:
    with path.open(encoding=ENCODING, newline="") as file:
        return list(csv.DictReader(file))


def committed_fleet() -> dict[str, Any]:
    return read_fleet(COMMITTED)


def read_fleet(folder: Path) -> dict[str, Any]:
    fleet: dict[str, Any] = json.loads((folder / FLEET_FILE).read_text(encoding="utf-8"))
    return fleet


def addresses_in_be_er_sheva(count: int) -> list[Address]:
    return [
        Address(f"הרימון {n}, באר שבע", 34.75 + n / 10_000, 31.25 + n / 10_000)
        for n in range(1, count + 1)
    ]


def read_lines(path: Path) -> list[str]:
    return path.read_text(encoding=ENCODING).splitlines()


def read_match_types(mappings: Path) -> dict[str, str]:
    kinds = {}
    for path in mappings.iterdir():
        stub = json.loads(path.read_text(encoding="utf-8"))
        text = stub["request"]["formParameters"]["SingleLine"]["equalTo"]
        kinds[text] = stub["response"]["jsonBody"]["candidates"][0]["attributes"]["Addr_type"]
    return kinds


def run(*arguments: str) -> None:
    main(list(arguments), now=lambda: LATE_EVENING_UTC)


@pytest.fixture
def extract(tmp_path: Path) -> Path:
    """Seventy houses inside Be'er Sheva's box, each tagged with its city."""
    houses = [
        Node(
            id=n, location=(34.75 + n / 1000, 31.25), tags=address_tags("הרימון", str(n), "באר שבע")
        )
        for n in range(1, HOUSES + 1)
    ]
    return write_extract(tmp_path / "houses.osm.pbf", nodes=houses)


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
    carried = [order for order in day.orders if order.reference != HEAVY_ORDER]
    weight = sum((order.weight_kg for order in carried), TYPED_ORDER.weight_kg)
    volume = sum((order.volume_l for order in carried), TYPED_ORDER.volume_l)
    vehicle = day.vehicles[0]

    assert 4 * vehicle.capacity_kg < weight <= 5 * vehicle.capacity_kg
    assert 4 * vehicle.capacity_l < volume <= 5 * vehicle.capacity_l


def test_given_the_same_seed_on_two_dates_when_generated_then_the_orders_are_the_same() -> None:
    addresses = addresses_in_be_er_sheva(DEMO_ORDERS + 10)

    first = generate_demo_day(addresses, DEMO_DATE)
    second = generate_demo_day(addresses, OTHER_DATE)

    assert first.day.orders == second.day.orders
    assert first.plates == second.plates
    assert first.blank_priorities == second.blank_priorities
    assert first.day.date != second.day.date


def test_given_addresses_with_a_door_detail_or_sent_alike_when_generated_then_none_is_used() -> (
    None
):
    detailed = Address("הרימון 1, כניסה ב, באר שבע", 34.76, 31.26)
    alike = Address("הרימון 1 באר שבע", 34.77, 31.27)
    addresses = [*addresses_in_be_er_sheva(DEMO_ORDERS + 1), detailed, alike]

    used = {order.address for order in generate_demo_day(addresses, DEMO_DATE).day.orders}

    assert detailed not in used
    assert alike not in used


def test_given_an_extract_when_the_day_is_generated_then_its_files_hold_the_drawn_day(
    extract: Path, tmp_path: Path
) -> None:
    day_folder, mappings = tmp_path / "day", tmp_path / "mappings"
    expected = generate_demo_day(read_addresses(extract, BEER_SHEVA_BOX), DEMO_DATE)

    run(
        "--generate", "--extract", str(extract), "--date", DEMO_DATE.isoformat(),
        "--day", str(day_folder), "--mappings", str(mappings),
    )  # fmt: skip

    rows = read_rows(day_folder / ORDERS_FILE)
    assert len(rows) == DEMO_ORDERS
    for row, order in zip(rows, expected.day.orders, strict=True):
        blank = order.reference in expected.blank_priorities
        assert row == {
            "ref": order.reference,
            "name": order.customer_name,
            "address": order.address.text,
            "phone": order.phone,
            "date": DEMO_DATE.strftime(DATE_FORMAT),
            "from": order.window_start.strftime("%H:%M"),
            "to": order.window_end.strftime("%H:%M"),
            "kg": str(order.weight_kg),
            "litres": str(order.volume_l),
            "min": str(order.service_minutes),
            "pri": str(BAD_PRIORITY)
            if order.reference == BAD_ORDER
            else ("" if blank else str(order.priority)),
            "door": "no",
        }
    assert sum(row["pri"] == "" for row in rows) == len(expected.blank_priorities) > 0
    assert read_rows(day_folder / FIX_FILE) == [
        {**row, "pri": str(order.priority)}
        for row, order in zip(rows, expected.day.orders, strict=True)
        if order.reference == BAD_ORDER
    ]

    fleet = read_fleet(day_folder)
    depot = expected.day.depot
    assert fleet["depot"] == {
        "name": DEPOT_NAME,
        "location": {"latitude": depot.address.latitude, "longitude": depot.address.longitude},
        "hours": {"opens": "07:00", "closes": "21:00"},
    }
    assert fleet["vehicles"] == [
        {
            "name": vehicle.name,
            "plate": plate,
            "capacityKg": int(vehicle.capacity_kg),
            "capacityLitres": int(vehicle.capacity_l),
            "startDepot": DEPOT_NAME,
            "endDepot": DEPOT_NAME,
        }
        for vehicle, plate in zip(expected.day.vehicles, expected.plates, strict=True)
    ]
    shift = {"start": "07:00", "end": "21:00"}
    assert fleet["drivers"] == [
        {
            "name": driver.name,
            "phone": driver.phone,
            "account": account,
            "defaultShift": shift,
            "defaultVehicle": driver.default_vehicle.name,
        }
        for driver, account in zip(expected.day.drivers, DRIVER_ACCOUNTS, strict=True)
    ]
    assert fleet["roster"] == {
        "date": DEMO_DATE.isoformat(),
        "entries": [
            {"driver": account, "vehicle": driver.default_vehicle.name, "shift": shift}
            for driver, account in zip(expected.day.drivers, DRIVER_ACCOUNTS, strict=True)
        ],
    }

    assert read_location_entries(day_folder) == [
        {
            "reference": order.reference,
            "address": order.address.text,
            "latitude": order.address.latitude,
            "longitude": order.address.longitude,
        }
        for order in expected.day.orders
    ]
    assert len(list(mappings.iterdir())) == DEMO_ORDERS


def test_given_a_door_detail_as_the_doubtful_address_when_generating_then_nothing_is_written(
    extract: Path, tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    day_folder, mappings = tmp_path / "day", tmp_path / "mappings"

    with pytest.raises(SystemExit):
        run(
            "--generate", "--extract", str(extract), "--day", str(day_folder),
            "--mappings", str(mappings), "--doubtful", "הרימון 1, דירה 3, באר שבע",
            "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
        )  # fmt: skip

    assert "door detail" in capsys.readouterr().err
    assert not day_folder.exists()
    assert not mappings.exists()


def test_given_generate_into_another_folder_without_mappings_when_run_then_refused(
    extract: Path, tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        run("--generate", "--extract", str(extract), "--out", str(tmp_path / "elsewhere"))

    assert "needs --mappings too" in capsys.readouterr().err
    assert not (tmp_path / "elsewhere").exists()


def test_given_an_extract_without_generate_when_run_then_refused_naming_it(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        run("--extract", str(tmp_path / "nowhere.osm.pbf"), "--out", str(tmp_path / "day"))

    assert "--extract goes only with --generate" in capsys.readouterr().err
    assert not (tmp_path / "day").exists()


def test_given_the_committed_csv_when_read_then_its_header_is_table_a1s_headers() -> None:
    with (COMMITTED / ORDERS_FILE).open(encoding=ENCODING, newline="") as file:
        header = next(csv.reader(file))

    assert header == list(TABLE_A1_COLUMNS)


# Two test names here run past the line length. Each states its whole case, so neither is cut.
def test_given_the_committed_csv_when_read_then_every_window_priority_weight_and_volume_is_valid() -> None:  # noqa: E501  # fmt: skip
    rows = committed_rows()
    fleet = committed_fleet()
    shifts = [driver["defaultShift"] for driver in fleet["drivers"]]
    hours = fleet["depot"]["hours"]
    bounds = [(s["start"], s["end"]) for s in shifts] + [(hours["opens"], hours["closes"])]

    assert len(rows) == DEMO_ORDERS
    assert len({row["ref"] for row in rows}) == DEMO_ORDERS
    assert len({row["date"] for row in rows}) == 1
    for row in rows:
        start, end = time.fromisoformat(row["from"]), time.fromisoformat(row["to"])
        assert start < end
        for opens, closes in bounds:
            assert time.fromisoformat(opens) <= start and end <= time.fromisoformat(closes)
        if row["ref"] == BAD_ORDER:
            assert row["pri"] == str(BAD_PRIORITY)
        else:
            assert row["pri"] == "" or 1 <= int(row["pri"]) <= 5
        for quantity in (Decimal(row["kg"]), Decimal(row["litres"])):
            assert quantity > 0
            assert quantity == quantity.quantize(Decimal("0.01"))
        assert row["door"] == "no"
    assert 0 < sum(row["pri"] == "" for row in rows) < DEMO_ORDERS // 10


def test_given_the_committed_day_when_its_phones_are_read_then_all_65_differ_in_the_range() -> None:
    phones = [row["phone"] for row in committed_rows()]
    phones += [driver["phone"] for driver in committed_fleet()["drivers"]]

    assert len(set(phones)) == len(phones) == DEMO_ORDERS + DEMO_VEHICLES
    for phone in phones:
        assert DEMO_PHONE.fullmatch(phone)
        assert int(phone.replace("-", "")) in PHONE_RANGE


def test_given_the_committed_csv_when_compared_then_the_cores_copy_is_identical() -> None:
    assert CORE_COPY.read_bytes() == (COMMITTED / ORDERS_FILE).read_bytes()


def test_given_the_committed_fleet_when_read_then_5_drivers_each_with_a_shift_and_a_vehicle() -> (
    None
):
    fleet = committed_fleet()
    vehicles = {vehicle["name"] for vehicle in fleet["vehicles"]}
    drivers = fleet["drivers"]

    assert len(drivers) == 5
    assert [driver["account"] for driver in drivers] == list(DRIVER_ACCOUNTS)
    assert {driver["defaultVehicle"] for driver in drivers} == vehicles
    for driver in drivers:
        shift = driver["defaultShift"]
        assert time.fromisoformat(shift["start"]) < time.fromisoformat(shift["end"])
        assert driver["name"]
    assert fleet["roster"]["entries"] == [
        {"driver": d["account"], "vehicle": d["defaultVehicle"], "shift": d["defaultShift"]}
        for d in drivers
    ]
    assert (
        date.fromisoformat(fleet["roster"]["date"]).strftime(DATE_FORMAT)
        == (committed_rows()[0]["date"])
    )


def test_given_the_committed_fleet_when_read_then_its_vehicles_differ_and_use_its_depot() -> None:
    fleet = committed_fleet()
    vehicles = fleet["vehicles"]
    hours = fleet["depot"]["hours"]

    assert len({vehicle["name"] for vehicle in vehicles}) == 5
    assert len({vehicle["plate"].replace("-", "") for vehicle in vehicles}) == 5
    for vehicle in vehicles:
        assert vehicle["startDepot"] == vehicle["endDepot"] == fleet["depot"]["name"]
    assert time.fromisoformat(hours["opens"]) < time.fromisoformat(hours["closes"])


def test_given_the_committed_fleet_when_read_then_its_load_needs_all_5_vehicles() -> None:
    fleet = committed_fleet()
    vehicles = fleet["vehicles"]
    rows = [row for row in committed_rows() if row["ref"] != HEAVY_ORDER]
    typed = fleet[TYPED_IN]["order"]
    weight = sum((Decimal(row["kg"]) for row in rows), Decimal(typed["weightKg"]))
    volume = sum((Decimal(row["litres"]) for row in rows), Decimal(typed["volumeLitres"]))
    capacity_kg = {vehicle["capacityKg"] for vehicle in vehicles}
    capacity_l = {vehicle["capacityLitres"] for vehicle in vehicles}

    assert len(vehicles) == 5
    assert len(capacity_kg) == len(capacity_l) == 1
    assert 4 * min(capacity_kg) < weight <= 5 * min(capacity_kg)
    assert 4 * min(capacity_l) < volume <= 5 * min(capacity_l)


def test_given_the_seeded_accounts_when_read_then_the_drivers_are_the_fleets_accounts() -> None:
    entries = dict(
        line.split("=", 1)
        for line in SEEDED_ACCOUNTS.read_text(encoding="utf-8").splitlines()
        if line and not line.startswith("#")
    )
    drivers = sorted(
        entries[key.removesuffix(".roles") + ".address"]
        for key, roles in entries.items()
        if key.endswith(".roles") and roles == "DRIVER"
    )

    assert drivers == list(DRIVER_ACCOUNTS)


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
    places = [place for place in read_places(COMMITTED) if not place.doubtful]

    assert [place.address for place in places] == [row["address"] for row in committed_rows()]


def test_given_the_committed_day_and_its_own_date_when_re_dated_then_nothing_changes(
    tmp_path: Path,
) -> None:
    own = date.fromisoformat(committed_fleet()["roster"]["date"])

    copy_with_new_date(COMMITTED, tmp_path, own)

    for name in (ORDERS_FILE, FIX_FILE, FLEET_FILE, LOCATIONS_FILE, MATRIX_FILE):
        assert (tmp_path / name).read_bytes() == (COMMITTED / name).read_bytes()


def test_given_a_day_re_dated_in_its_own_folder_when_read_then_only_its_dates_changed(
    tmp_path: Path,
) -> None:
    folder = tmp_path / "day"
    copy_with_new_date(COMMITTED, folder, DEMO_DATE)
    before = (folder / ORDERS_FILE).read_bytes()

    copy_with_new_date(folder, folder, OTHER_DATE)

    assert read_fleet(folder)["roster"]["date"] == OTHER_DATE.isoformat()
    old, new = DEMO_DATE.strftime(DATE_FORMAT), OTHER_DATE.strftime(DATE_FORMAT)
    assert (folder / ORDERS_FILE).read_bytes() == before.replace(old.encode(), new.encode())
    assert (folder / LOCATIONS_FILE).read_bytes() == (COMMITTED / LOCATIONS_FILE).read_bytes()


def test_given_two_dates_when_the_day_is_re_dated_then_only_the_date_column_and_the_roster_date_differ(  # noqa: E501 (the name states the whole case)
    tmp_path: Path,
) -> None:
    first, second = tmp_path / "first", tmp_path / "second"

    copy_with_new_date(COMMITTED, first, DEMO_DATE)
    copy_with_new_date(COMMITTED, second, OTHER_DATE)

    first_rows, second_rows = read_lines(first / ORDERS_FILE), read_lines(second / ORDERS_FILE)
    assert first_rows[0] == second_rows[0]
    assert all(
        a.replace("09/03/2027", "15/06/2027") == b
        for a, b in zip(first_rows[1:], second_rows[1:], strict=True)
    )
    assert all(",09/03/2027," in row for row in first_rows[1:])
    first_fleet, second_fleet = read_fleet(first), read_fleet(second)
    assert first_fleet["roster"].pop("date") == "2027-03-09"
    assert second_fleet["roster"].pop("date") == "2027-06-15"
    assert first_fleet == second_fleet
    assert (first / LOCATIONS_FILE).read_bytes() == (second / LOCATIONS_FILE).read_bytes()


def test_given_two_dates_when_the_day_is_re_dated_then_the_mappings_are_identical(
    tmp_path: Path,
) -> None:
    def write_and_read_stubs(day_date: date) -> dict[str, bytes]:
        mappings = tmp_path / f"mappings-{day_date}"
        run(
            "--date", day_date.isoformat(), "--day", str(COMMITTED),
            "--out", str(tmp_path / f"day-{day_date}"), "--mappings", str(mappings),
        )  # fmt: skip
        return {path.name: path.read_bytes() for path in sorted(mappings.iterdir())}

    first, second = write_and_read_stubs(DEMO_DATE), write_and_read_stubs(OTHER_DATE)

    assert len(first) == len(read_places(COMMITTED))
    assert first == second


def test_given_the_committed_day_when_its_stubs_are_written_again_then_they_are_the_committed_ones(
    tmp_path: Path,
) -> None:
    run("--day", str(COMMITTED), "--out", str(tmp_path / "day"), "--mappings", str(tmp_path / "m"))

    committed = {p.name: p.read_bytes() for p in COMMITTED_MAPPINGS.glob(f"{STUB_PREFIX}-*.json")}
    written = {p.name: p.read_bytes() for p in (tmp_path / "m").iterdir()}
    assert written == committed


def test_given_no_date_when_generated_then_tomorrow_in_israel_is_used(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    out = tmp_path / "day"

    run("--day", str(COMMITTED), "--out", str(out), "--mappings", str(tmp_path / "m"))

    assert read_fleet(out)["roster"]["date"] == "2026-12-25"
    assert all(",25/12/2026," in row for row in read_lines(out / ORDERS_FILE)[1:])
    assert capsys.readouterr().out.startswith("wrote the demo day for 2026-12-25 to ")


def test_given_a_past_date_when_generated_then_it_is_refused(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    out, mappings = tmp_path / "day", tmp_path / "m"

    with pytest.raises(SystemExit):
        run(
            "--date", "2026-12-23", "--day", str(COMMITTED), "--out", str(out),
            "--mappings", str(mappings),
        )  # fmt: skip

    assert "2026-12-23 is in the past: today in Israel is 2026-12-24" in capsys.readouterr().err
    assert not out.exists()
    assert not mappings.exists()


def test_given_a_date_over_a_year_ahead_when_run_then_it_is_refused_naming_the_limit(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    out, mappings = tmp_path / "day", tmp_path / "m"

    with pytest.raises(SystemExit):
        run(
            "--date", "2027-12-25", "--day", str(COMMITTED), "--out", str(out),
            "--mappings", str(mappings),
        )  # fmt: skip

    assert "the core takes orders up to 2027-12-24" in capsys.readouterr().err
    assert not out.exists()
    assert not mappings.exists()


def test_given_generate_without_an_extract_when_run_then_refused_naming_it(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        run("--generate", "--out", str(tmp_path))

    assert "--generate needs --extract" in capsys.readouterr().err


@pytest.mark.parametrize(
    "arguments",
    [
        ["--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE],
        ["--doubtful", DOUBTFUL, "--doubtful-place", DOUBTFUL_PLACE],
        ["--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT],
    ],
)
def test_given_half_of_the_doubtful_pick_when_run_then_refused(
    tmp_path: Path, capsys: pytest.CaptureFixture[str], arguments: list[str]
) -> None:
    with pytest.raises(SystemExit):
        run("--day", str(COMMITTED), "--out", str(tmp_path / "day"), *arguments)

    assert "--doubtful, --doubtful-at and --doubtful-place go together" in capsys.readouterr().err
    assert not (tmp_path / "day").exists()


@pytest.mark.parametrize("point", ["31.25", "north,east", "31.77,35.21"])
def test_given_a_doubtful_point_that_is_malformed_or_outside_when_run_then_refused(
    tmp_path: Path, point: str
) -> None:
    with pytest.raises(SystemExit):
        run(
            "--day", str(COMMITTED), "--out", str(tmp_path / "day"),
            "--doubtful", DOUBTFUL, "--doubtful-at", point, "--doubtful-place", DOUBTFUL_PLACE,
        )  # fmt: skip

    assert not (tmp_path / "day").exists()


def test_given_a_doubtful_address_outside_the_csv_when_run_then_it_alone_is_partial_and_kept(
    tmp_path: Path,
) -> None:
    out, mappings = tmp_path / "day", tmp_path / "m"

    run(
        "--day", str(COMMITTED), "--out", str(out), "--mappings", str(mappings),
        "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
    )  # fmt: skip

    kinds = read_match_types(mappings)
    assert len(kinds) == DEMO_ORDERS + 1
    assert kinds.pop(normalize_address(DOUBTFUL)) == "StreetName"
    assert set(kinds.values()) == {"PointAddress"}
    assert read_location_entries(out)[-1] == {
        "address": DOUBTFUL,
        "latitude": 31.2489,
        "longitude": 34.7921,
        "doubtful": True,
    }
    assert DOUBTFUL not in {row["address"] for row in read_rows(out / ORDERS_FILE)}


def test_given_a_day_with_a_doubtful_pick_when_re_dated_again_without_one_then_it_stays_partial(
    tmp_path: Path,
) -> None:
    picked, again, mappings = tmp_path / "picked", tmp_path / "again", tmp_path / "m"
    run(
        "--day", str(COMMITTED), "--out", str(picked), "--mappings", str(mappings),
        "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
    )  # fmt: skip

    run(
        "--date", OTHER_DATE.isoformat(), "--day", str(picked), "--out", str(again),
        "--mappings", str(mappings),
    )  # fmt: skip

    assert read_match_types(mappings)[normalize_address(DOUBTFUL)] == "StreetName"
    assert len(list(mappings.iterdir())) == DEMO_ORDERS + 1
    assert read_location_entries(again) == read_location_entries(picked)


def test_given_a_new_doubtful_pick_when_run_then_it_replaces_the_old_one(tmp_path: Path) -> None:
    picked, again, mappings = tmp_path / "picked", tmp_path / "again", tmp_path / "m"
    other = "מרכז הנגב, באר שבע"
    run(
        "--day", str(COMMITTED), "--out", str(picked), "--mappings", str(mappings),
        "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
    )  # fmt: skip

    run(
        "--day", str(picked), "--out", str(again), "--mappings", str(mappings),
        "--doubtful", other, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
    )  # fmt: skip

    assert [place.address for place in read_places(again) if place.doubtful] == [other]
    assert normalize_address(DOUBTFUL) not in read_match_types(mappings)


def test_given_a_doubtful_address_that_is_a_csv_row_when_run_then_refused(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    row = committed_rows()[6]["address"]

    with pytest.raises(SystemExit):
        run(
            "--day", str(COMMITTED), "--out", str(tmp_path / "day"),
            "--mappings", str(tmp_path / "m"), "--doubtful", row, "--doubtful-at", DOUBTFUL_AT,
            "--doubtful-place", DOUBTFUL_PLACE,
        )  # fmt: skip

    assert "sent as one text" in capsys.readouterr().err
    assert not (tmp_path / "m").exists()


def test_given_a_doubtful_pick_when_run_then_the_typed_in_customer_stands_at_its_place(
    tmp_path: Path,
) -> None:
    out = tmp_path / "day"

    run(
        "--day", str(COMMITTED), "--out", str(out), "--mappings", str(tmp_path / "m"),
        "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_PLACE,
    )  # fmt: skip

    customer = read_fleet(out)[TYPED_IN]["customer"]
    assert customer["address"] == DOUBTFUL
    assert customer["location"] == {"latitude": 31.2499, "longitude": 34.79866}
    assert customer["phone"] not in {row["phone"] for row in read_rows(out / ORDERS_FILE)}


def test_given_a_doubtful_place_at_its_esri_point_when_run_then_refused_as_nothing_to_drag(
    tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    with pytest.raises(SystemExit):
        run(
            "--day", str(COMMITTED), "--out", str(tmp_path / "day"),
            "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", DOUBTFUL_AT,
        )  # fmt: skip

    assert "nothing to drag" in capsys.readouterr().err
    assert not (tmp_path / "day").exists()


def test_given_the_committed_day_when_re_dated_then_the_fix_file_holds_the_new_date(
    tmp_path: Path,
) -> None:
    out = tmp_path / "day"

    copy_with_new_date(COMMITTED, out, OTHER_DATE)

    fixed = read_rows(out / FIX_FILE)
    assert [row["ref"] for row in fixed] == [BAD_ORDER]
    assert fixed[0]["date"] == OTHER_DATE.strftime(DATE_FORMAT)


def test_given_another_pick_when_run_then_the_typed_in_customer_moves_to_its_place(
    tmp_path: Path,
) -> None:
    out = tmp_path / "day"

    run(
        "--day", str(COMMITTED), "--out", str(out), "--mappings", str(tmp_path / "m"),
        "--doubtful", OTHER_PICK, "--doubtful-at", "31.2400,34.7900",
        "--doubtful-place", "31.2410,34.7950",
    )  # fmt: skip

    before, after = committed_fleet()[TYPED_IN], read_fleet(out)[TYPED_IN]
    assert after["customer"] == {
        **before["customer"],
        "address": OTHER_PICK,
        "location": {"latitude": 31.241, "longitude": 34.795},
    }
    assert after["order"] == before["order"]


def test_given_the_demo_parameters_when_generated_then_one_order_exceeds_a_vehicle_by_20_kg() -> (
    None
):
    day = generate_demo_day(addresses_in_be_er_sheva(DEMO_ORDERS + 10), DEMO_DATE).day
    capacity = day.vehicles[0].capacity_kg

    too_heavy = [order for order in day.orders if order.weight_kg > capacity]

    assert [order.reference for order in too_heavy] == [HEAVY_ORDER]
    assert too_heavy[0].weight_kg == capacity + 20


def test_given_the_committed_fleet_when_read_then_it_has_a_tenth_to_spare_over_its_load() -> None:
    fleet = committed_fleet()
    rows = [row for row in committed_rows() if row["ref"] != HEAVY_ORDER]
    order = fleet[TYPED_IN]["order"]
    for cell, field, typed in (
        ("kg", "capacityKg", order["weightKg"]),
        ("litres", "capacityLitres", order["volumeLitres"]),
    ):
        load = sum((Decimal(row[cell]) for row in rows), Decimal(typed))
        assert sum(vehicle[field] for vehicle in fleet["vehicles"]) >= load * Decimal("1.1")


def test_given_the_demo_parameters_when_generated_then_the_fleet_has_a_tenth_to_spare() -> None:
    day = generate_demo_day(addresses_in_be_er_sheva(DEMO_ORDERS + 10), DEMO_DATE).day
    carried = [order for order in day.orders if order.reference != HEAVY_ORDER]
    weight = sum((order.weight_kg for order in carried), TYPED_ORDER.weight_kg)

    assert DEMO_VEHICLES * day.vehicles[0].capacity_kg >= weight * Decimal("1.1")


def test_given_a_picked_day_when_generated_again_without_a_pick_then_the_typed_in_customer_stays(
    extract: Path,
    tmp_path: Path,
) -> None:
    folder = tmp_path / "day"
    folder.mkdir()
    for name in (FLEET_FILE, LOCATIONS_FILE):
        shutil.copyfile(COMMITTED / name, folder / name)

    run(
        "--generate", "--extract", str(extract), "--day", str(folder),
        "--mappings", str(tmp_path / "m"),
    )  # fmt: skip

    customer = read_fleet(folder)[TYPED_IN]["customer"]
    kept = committed_fleet()[TYPED_IN]["customer"]
    assert (customer["address"], customer["location"]) == (kept["address"], kept["location"])


@pytest.mark.parametrize("point", ["31.25", "north,east", "31.77,35.21"])
def test_given_a_right_place_that_is_malformed_or_outside_when_run_then_refused_naming_its_option(
    tmp_path: Path, capsys: pytest.CaptureFixture[str], point: str
) -> None:
    with pytest.raises(SystemExit):
        run(
            "--day", str(COMMITTED), "--out", str(tmp_path / "day"),
            "--doubtful", DOUBTFUL, "--doubtful-at", DOUBTFUL_AT, "--doubtful-place", point,
        )  # fmt: skip

    assert "--doubtful-place " in capsys.readouterr().err
    assert not (tmp_path / "day").exists()


def test_given_the_committed_typed_in_when_read_then_its_reference_phone_and_place_fit() -> None:
    fleet = committed_fleet()
    rows = committed_rows()
    customer, order = fleet[TYPED_IN]["customer"], fleet[TYPED_IN]["order"]
    corners = json.loads(REGION.read_text(encoding="utf-8"))["geometry"]["coordinates"][0]
    place = customer["location"]

    assert order["reference"] not in {row["ref"] for row in rows}
    assert DEMO_PHONE.fullmatch(customer["phone"])
    assert customer["phone"] not in {row["phone"] for row in rows}
    assert customer["phone"] not in {driver["phone"] for driver in fleet["drivers"]}
    assert min(c[0] for c in corners) <= place["longitude"] <= max(c[0] for c in corners)
    assert min(c[1] for c in corners) <= place["latitude"] <= max(c[1] for c in corners)


def test_given_the_bad_row_with_a_blank_priority_when_written_then_refused_and_nothing_written(
    tmp_path: Path,
) -> None:
    demo = generate_demo_day(addresses_in_be_er_sheva(DEMO_ORDERS + 10), DEMO_DATE)
    blank = replace(demo, blank_priorities=frozenset({BAD_ORDER}))

    with pytest.raises(ValueError, match=BAD_ORDER):
        write_demo_day(blank, tmp_path / "day", to_location_entries(blank), None)

    assert not (tmp_path / "day").exists()


# --replace: a row whose address real Esri doesn't match exactly gets another house.

NEAR_STREET = "הזית"


@pytest.fixture
def generated_day(extract: Path, tmp_path: Path) -> tuple[Path, Path]:
    """A day drawn from `extract`, whose houses all stand on one street, and its stubs' folder."""
    day_folder, mappings = tmp_path / "day", tmp_path / "mappings"
    run(
        "--generate", "--extract", str(extract), "--date", DEMO_DATE.isoformat(),
        "--day", str(day_folder), "--mappings", str(mappings),
    )  # fmt: skip
    return day_folder, mappings


def write_replacement_extract(tmp_path: Path, row: dict[str, str]) -> tuple[Path, str]:
    """`extract`'s houses, three more on the day's street, and one nearer the row on another street.

    Returns:
        The extract, and the text of the house the row should get: the nearest of the three, since
        a street no other row stands on may be one Esri doesn't know.
    """
    old = next(
        e for e in read_location_entries(tmp_path / "day") if e.get("reference") == row["ref"]
    )
    houses = [
        Node(
            id=n, location=(34.75 + n / 1000, 31.25), tags=address_tags("הרימון", str(n), "באר שבע")
        )
        for n in range(1, HOUSES + 1)
    ]
    for n, offset in ((1, 0.004), (2, 0.0005), (3, 0.002)):
        location = (old["longitude"] + offset, old["latitude"] + 0.0005)
        number = str(HOUSES + n)
        houses.append(
            Node(id=HOUSES + n, location=location, tags=address_tags("הרימון", number, "באר שבע"))
        )
    nearer = (old["longitude"], old["latitude"] + 0.0001)
    houses.append(
        Node(id=HOUSES + 4, location=nearer, tags=address_tags(NEAR_STREET, "1", "באר שבע"))
    )
    expected = f"הרימון {HOUSES + 2}, באר שבע"
    return write_extract(tmp_path / "replacements.osm.pbf", nodes=houses), expected


def test_given_a_row_to_replace_when_run_then_it_alone_gets_the_nearest_house_on_a_days_street(
    generated_day: tuple[Path, Path], tmp_path: Path
) -> None:
    day_folder, mappings = generated_day
    before = read_rows(day_folder / ORDERS_FILE)
    fleet_before = read_fleet(day_folder)
    row = next(r for r in before if r["ref"] not in (BAD_ORDER, HEAVY_ORDER))
    replacements, expected = write_replacement_extract(tmp_path, row)

    run("--replace", row["ref"], "--extract", str(replacements), "--day", str(day_folder),
        "--mappings", str(mappings))  # fmt: skip

    after = read_rows(day_folder / ORDERS_FILE)
    assert after == [{**r, "address": expected} if r["ref"] == row["ref"] else r for r in before]
    entry = next(e for e in read_location_entries(day_folder) if e.get("reference") == row["ref"])
    assert entry["address"] == expected
    assert read_fleet(day_folder) == fleet_before
    assert normalize_address(expected) in read_match_types(mappings)
    assert normalize_address(row["address"]) not in read_match_types(mappings)


def test_given_the_bad_row_to_replace_when_run_then_the_fix_file_gets_the_same_house(
    generated_day: tuple[Path, Path], tmp_path: Path
) -> None:
    day_folder, mappings = generated_day
    row = next(r for r in read_rows(day_folder / ORDERS_FILE) if r["ref"] == BAD_ORDER)
    replacements, expected = write_replacement_extract(tmp_path, row)

    run("--replace", BAD_ORDER, "--extract", str(replacements), "--day", str(day_folder),
        "--mappings", str(mappings))  # fmt: skip

    assert [r["address"] for r in read_rows(day_folder / FIX_FILE)] == [expected]
    assert (
        next(r for r in read_rows(day_folder / ORDERS_FILE) if r["ref"] == BAD_ORDER)["address"]
        == expected
    )


def test_given_a_reference_that_is_no_row_when_replaced_then_refused_and_nothing_written(
    generated_day: tuple[Path, Path], extract: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    day_folder, mappings = generated_day
    before = (day_folder / ORDERS_FILE).read_bytes()

    with pytest.raises(SystemExit):
        run("--replace", "SYN-179-9999", "--extract", str(extract), "--day", str(day_folder),
            "--mappings", str(mappings))  # fmt: skip

    assert "SYN-179-9999" in capsys.readouterr().err
    assert (day_folder / ORDERS_FILE).read_bytes() == before


def test_given_no_free_house_on_a_days_street_when_replaced_then_refused_naming_the_row(
    generated_day: tuple[Path, Path], tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    day_folder, mappings = generated_day
    row = read_rows(day_folder / ORDERS_FILE)[0]
    before = (day_folder / ORDERS_FILE).read_bytes()
    elsewhere = write_extract(
        tmp_path / "elsewhere.osm.pbf",
        nodes=[Node(id=1, location=(34.80, 31.25), tags=address_tags(NEAR_STREET, "1", "באר שבע"))],
    )

    with pytest.raises(SystemExit):
        run("--replace", row["ref"], "--extract", str(elsewhere), "--day", str(day_folder),
            "--mappings", str(mappings))  # fmt: skip

    assert row["ref"] in capsys.readouterr().err
    assert (day_folder / ORDERS_FILE).read_bytes() == before


@pytest.mark.parametrize(
    "extra",
    [
        ("--generate",),
        ("--date", "2027-03-09"),
        ("--out", "elsewhere"),
        ("--doubtful", DOUBTFUL),
        ("--doubtful-at", DOUBTFUL_AT),
        ("--doubtful-place", DOUBTFUL_PLACE),
    ],
)
def test_given_replace_with_another_mode_when_run_then_refused_and_no_file_changes(
    generated_day: tuple[Path, Path],
    extract: Path,
    extra: tuple[str, ...],
    capsys: pytest.CaptureFixture[str],
) -> None:
    day_folder, mappings = generated_day
    row = read_rows(day_folder / ORDERS_FILE)[0]
    before = read_files(day_folder, mappings)

    with pytest.raises(SystemExit):
        run("--replace", row["ref"], "--extract", str(extract), "--day", str(day_folder),
            "--mappings", str(mappings), *extra)  # fmt: skip

    assert "--replace goes alone" in capsys.readouterr().err
    assert read_files(day_folder, mappings) == before


def test_given_replace_without_an_extract_when_run_then_refused_naming_it(
    generated_day: tuple[Path, Path], capsys: pytest.CaptureFixture[str]
) -> None:
    day_folder, _ = generated_day

    with pytest.raises(SystemExit):
        run("--replace", BAD_ORDER, "--day", str(day_folder))

    assert "--replace needs --extract" in capsys.readouterr().err


def row_at(
    reference: str, address: str, longitude: float = 34.80, latitude: float = 31.25
) -> dict[str, Any]:
    return {
        "reference": reference,
        "address": address,
        "latitude": latitude,
        "longitude": longitude,
    }


ROW_THAT_MISSED = row_at("A", "הזית 1, באר שבע")
ANOTHER_ROW = row_at("B", "הרימון 1, באר שבע")
FARTHER_HOUSE = Address("הרימון 8, באר שבע", 34.801, 31.25)


@pytest.mark.parametrize(
    ("entries", "nearer_house"),
    [
        pytest.param(
            [ROW_THAT_MISSED, ANOTHER_ROW],
            Address("הרימון 9, עומר", 34.8001, 31.25),
            id="a street of that name in another town",
        ),
        pytest.param(
            [ROW_THAT_MISSED, ANOTHER_ROW],
            Address("הזית 2, באר שבע", 34.8001, 31.25),
            id="the street only the named row stands on",
        ),
        pytest.param(
            [
                row_at("A", "הגפן 1, באר שבע"),
                ANOTHER_ROW,
                {
                    "address": "הזית 1, באר שבע",
                    "latitude": 31.25,
                    "longitude": 34.80,
                    DOUBTFUL_KEY: True,
                },
            ],
            Address("הזית 2, באר שבע", 34.8001, 31.25),
            id="the street only the doubtful address stands on",
        ),
        pytest.param(
            [ROW_THAT_MISSED, ANOTHER_ROW],
            Address("הרימון 5/דירה, באר שבע", 34.8001, 31.25),
            id="a house with a door detail",
        ),
        pytest.param(
            [ROW_THAT_MISSED, ANOTHER_ROW],
            Address("הרימון 9, באר שבע", 34.80, 31.2510),
            id="a house nearer in degrees but farther on the ground",
        ),
    ],
)
def test_given_a_nearer_house_it_may_not_use_when_replaced_then_the_farther_one_is_given(
    entries: list[dict[str, Any]], nearer_house: Address
) -> None:
    # 0.0011 degrees east is 105 m here, and 0.0010 north is 111 m.
    right = replace(FARTHER_HOUSE, longitude=34.8011)

    moved = replace_addresses(entries, ["A"], [nearer_house, right])

    assert moved[0]["address"] == right.text


def test_given_a_street_whose_known_house_has_a_letter_when_replaced_then_the_street_is_known() -> (
    None
):
    entries = [ROW_THAT_MISSED, row_at("B", "הרימון 12א, באר שבע")]

    moved = replace_addresses(entries, ["A"], [FARTHER_HOUSE])

    assert moved[0]["address"] == FARTHER_HOUSE.text


def test_given_two_rows_nearest_to_one_house_when_replaced_then_each_gets_its_own_in_order() -> (
    None
):
    entries = [ROW_THAT_MISSED, ANOTHER_ROW, row_at("C", "הזית 3, באר שבע")]
    next_house = Address("הרימון 9, באר שבע", 34.802, 31.25)

    moved = replace_addresses(entries, ["C", "A"], [FARTHER_HOUSE, next_house])

    assert moved == [
        row_at("A", next_house.text, longitude=34.802),
        ANOTHER_ROW,
        row_at("C", FARTHER_HOUSE.text, longitude=34.801),
    ]


def test_given_a_house_an_earlier_round_missed_when_avoided_then_it_never_comes_back() -> None:
    first_house = Address("הרימון 3, באר שבע", 34.80, 31.25)
    last_house = Address("הרימון 9, באר שבע", 34.804, 31.25)
    houses = [first_house, FARTHER_HOUSE, last_house]
    first_round = replace_addresses([row_at("A", first_house.text), ANOTHER_ROW], ["A"], houses)
    assert first_round[0]["address"] == FARTHER_HOUSE.text

    second_round = replace_addresses(first_round, ["A"], houses, [first_house.text])

    assert second_round[0]["address"] == last_house.text


def test_given_an_avoided_address_the_extract_lacks_when_replaced_then_refused_naming_it() -> None:
    # A slip that names no house would otherwise avoid nothing, and the one that missed come back.
    with pytest.raises(ValueError, match="הרימון 88, באר שבע is no address of the extract"):
        replace_addresses(
            [ROW_THAT_MISSED, ANOTHER_ROW], ["A"], [FARTHER_HOUSE], ["הרימון 88, באר שבע"]
        )


def read_files(*folders: Path) -> dict[str, bytes]:
    return {
        f"{folder.name}/{path.name}": path.read_bytes()
        for folder in folders
        for path in sorted(folder.iterdir())
    }


@dataclass(frozen=True)
class CommittedCopy:
    """The committed day and its stubs, copied, and an extract with a free house by two rows."""

    day: Path
    mappings: Path
    extract: Path
    houses: dict[str, Address]
    """By reference: the house each of the two rows should get."""

    def replace_rows(self, *arguments: str) -> None:
        run("--extract", str(self.extract), "--day", str(self.day),
            "--mappings", str(self.mappings), "--replace", *arguments)  # fmt: skip


@pytest.fixture
def committed_copy(tmp_path: Path) -> CommittedCopy:
    day, mappings = tmp_path / "day", tmp_path / "mappings"
    shutil.copytree(COMMITTED, day)
    shutil.copytree(COMMITTED_MAPPINGS, mappings)
    entries = {entry.get("reference"): entry for entry in read_location_entries(day)}
    street, town = "לימונית", "עומר"
    houses, nodes = {}, []
    for number, reference in enumerate(("SYN-179-0001", BAD_ORDER), 901):
        longitude = round(entries[reference]["longitude"] + 0.0002, 7)
        latitude = round(entries[reference]["latitude"] + 0.0003, 7)
        houses[reference] = Address(f"{street} {number}, {town}", longitude, latitude)
        nodes.append(
            Node(
                id=number,
                location=(longitude, latitude),
                tags=address_tags(street, str(number), town),
            )
        )
    return CommittedCopy(
        day, mappings, write_extract(tmp_path / "two.osm.pbf", nodes=nodes), houses
    )


def test_given_two_rows_of_the_committed_day_when_replaced_then_only_their_address_and_point_change(
    committed_copy: CommittedCopy,
) -> None:
    day, mappings, houses = committed_copy.day, committed_copy.mappings, committed_copy.houses
    before, entries = read_files(day, mappings), read_location_entries(day)

    committed_copy.replace_rows(*houses)

    after = read_files(day, mappings)
    expected_entries = []
    texts = {name: before[f"day/{name}"] for name in (ORDERS_FILE, FIX_FILE)}
    for entry in entries:
        house = houses.get(entry.get("reference", ""))
        if house is None:
            expected_entries.append(entry)
            continue
        moved = {"address": house.text, "latitude": house.latitude, "longitude": house.longitude}
        expected_entries.append({**entry, **moved})
        for name, text in texts.items():
            texts[name] = text.replace(entry["address"].encode(), house.text.encode())
    assert read_location_entries(day) == expected_entries
    assert {name: after[f"day/{name}"] for name in texts} == texts
    assert before.keys() == after.keys()
    assert {name for name in before if before[name] != after[name]} == {
        f"day/{ORDERS_FILE}",
        f"day/{FIX_FILE}",
        f"day/{LOCATIONS_FILE}",
        *(f"mappings/{STUB_PREFIX}-{reference[-3:]}.json" for reference in houses),
    }
    for reference, house in houses.items():
        stub = json.loads(after[f"mappings/{STUB_PREFIX}-{reference[-3:]}.json"])
        point = stub["response"]["jsonBody"]["candidates"][0]["location"]
        assert point == {"x": house.longitude, "y": house.latitude}


def test_given_an_address_to_avoid_when_run_then_the_row_gets_the_other_house(
    committed_copy: CommittedCopy,
) -> None:
    first, second = committed_copy.houses.values()

    committed_copy.replace_rows("SYN-179-0001", "--avoid", first.text)

    assert read_rows(committed_copy.day / ORDERS_FILE)[0]["address"] == second.text


@pytest.mark.parametrize(
    ("references", "named"),
    [
        pytest.param(("SYN-179-0001", "SYN-179-9999"), "SYN-179-9999", id="an unknown second row"),
        pytest.param(("SYN-179-0001", "SYN-179-0001"), "named twice", id="one row twice"),
    ],
)
def test_given_a_good_reference_and_a_bad_one_when_replaced_then_refused_and_no_file_changes(
    committed_copy: CommittedCopy,
    references: tuple[str, ...],
    named: str,
    capsys: pytest.CaptureFixture[str],
) -> None:
    before = read_files(committed_copy.day, committed_copy.mappings)

    with pytest.raises(SystemExit):
        committed_copy.replace_rows(*references)

    assert named in capsys.readouterr().err
    assert read_files(committed_copy.day, committed_copy.mappings) == before


def test_given_a_day_without_its_fix_file_when_replaced_then_no_other_file_changes(
    committed_copy: CommittedCopy,
) -> None:
    (committed_copy.day / FIX_FILE).unlink()
    before = read_files(committed_copy.day, committed_copy.mappings)

    with pytest.raises(FileNotFoundError):
        committed_copy.replace_rows("SYN-179-0001")

    assert read_files(committed_copy.day, committed_copy.mappings) == before


def test_given_replace_in_another_folder_without_mappings_when_run_then_refused_naming_them(
    committed_copy: CommittedCopy,
    tmp_path: Path,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture[str],
) -> None:
    # The default stubs are the committed day's. From here their path stays inside tmp_path.
    working_folder = tmp_path / "src" / "research"
    working_folder.mkdir(parents=True)
    monkeypatch.chdir(working_folder)
    before = read_files(committed_copy.day)

    with pytest.raises(SystemExit):
        run("--replace", "SYN-179-0001", "--extract", str(committed_copy.extract),
            "--day", str(committed_copy.day))  # fmt: skip

    assert "needs --mappings" in capsys.readouterr().err
    assert read_files(committed_copy.day) == before


def test_given_the_command_as_the_readme_gives_it_when_run_then_the_committed_day_and_stubs_move(
    committed_copy: CommittedCopy, tmp_path: Path
) -> None:
    # The README's call names neither --day nor --mappings, so both defaults have to be right. It
    # runs as a process whose output is cp1252, as a redirected one is on Windows.
    working_folder = tmp_path / "src" / "research"
    shutil.copytree(committed_copy.day, working_folder / "demo")
    stubs = tmp_path / "infra/deploy/wiremock/mappings/demo-day"
    shutil.copytree(committed_copy.mappings, stubs)
    old, new = committed_rows()[0]["address"], committed_copy.houses["SYN-179-0001"].text
    command = [sys.executable, "-m", "dispatchflow_research.generator.demo_day"]

    finished = subprocess.run(
        [*command, "--replace", "SYN-179-0001", "--extract", str(committed_copy.extract)],
        cwd=working_folder,
        env={**os.environ, "PYTHONIOENCODING": "cp1252"},
        capture_output=True,
        check=False,
    )

    assert finished.returncode == 0, finished.stderr.decode(errors="replace")
    assert read_rows(working_folder / "demo" / ORDERS_FILE)[0]["address"] == new
    assert normalize_address(new) in read_match_types(stubs)
    assert f"SYN-179-0001: {old} -> {new}" in finished.stdout.decode().splitlines()


def test_given_an_address_to_avoid_without_replace_when_run_then_refused(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.chdir(tmp_path)

    with pytest.raises(SystemExit):
        run("--avoid", "הרימון 8, באר שבע")

    assert "--avoid goes only with --replace" in capsys.readouterr().err
