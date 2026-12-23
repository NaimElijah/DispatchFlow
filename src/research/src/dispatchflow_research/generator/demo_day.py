r"""The Alpha demo's day: about 60 orders and 5 vehicles in Be'er Sheva (ARD §5.2, #179).

The day lives in `src/research/demo/`, committed for a reference date, in three files:

- `orders.csv`, the orders as Table A.1's CSV, which the web app's import screen takes (FR-10);
- `fleet.json`, the fleet as values to type into the forms, one entry per field: the depot, the
  vehicles, the drivers with the seeded Driver accounts (#181), and the date's roster (FR-04 to
  FR-06, FR-54);
- `locations.json`, where each order's address stands, from which the fake Esri's stubs are written
  (#165). The CSV holds no position, as Table A.1 has none.

By default the command re-dates the committed day: it copies the three files, changing only the
CSV's date column and the roster's date, so the addresses #222 checked stay the same whatever the
extract holds now. Run from `src/research`::

    uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]

The date is tomorrow in Israel when none is given, since an order's date can't be in the past
(BR-116) and a plan for a past date isn't solved (BR-118); a past date is refused. Either way the
command writes one stub per address into the fake Esri's mappings, the same for any date. With
`--generate --extract <the country's .osm.pbf>` it draws a new day from the extract instead, for
tuning only, into `demo/` by default.

The fixed parameters, beyond #159's own distributions:

- the seed, `DEMO_SEED`, and the counts, `DEMO_ORDERS` and `DEMO_VEHICLES`;
- each vehicle carries the day's weight and volume times `FLEET_HEADROOM`, shared by the vehicles
  and rounded up to `CAPACITY_STEP`, so four of them can't carry the day and five can;
- `BLANK_PRIORITIES` orders of priority 3 have the cell blank, which means 3 (BR-53);
- the windows and the drivers' shift are #159's, so each window lies inside the shift; the depot
  opens for that shift;
- `door` is `no` on every row, as #159 writes it;
- no address the core cuts a door detail from, and no two sent as one text, so each has its stub.
"""

import argparse
import csv
import json
import random
from collections.abc import Callable, Sequence
from dataclasses import dataclass, replace
from datetime import UTC, date, datetime, timedelta
from decimal import ROUND_CEILING, Decimal
from pathlib import Path
from typing import Any, Final
from zoneinfo import ZoneInfo

from dispatchflow_research.generator.__main__ import BEER_SHEVA_BOX
from dispatchflow_research.generator.addresses import Address, read_addresses
from dispatchflow_research.generator.csv_file import (
    DEFAULT_PRIORITY,
    ENCODING,
    TABLE_A1_COLUMNS,
    write_csv,
)
from dispatchflow_research.generator.day import SHIFT, DayParameters, SyntheticDay, generate
from dispatchflow_research.generator.fake_esri import (
    Place,
    holds_a_door_detail,
    normalize,
    write_stubs,
)

DEMO_SEED: Final = 179
DEMO_ORDERS: Final = 60
DEMO_VEHICLES: Final = 5
FLEET_HEADROOM: Final = Decimal("1.15")
"""How much more than the day's load the fleet carries: four vehicles carry 92 %, five 115 %."""
CAPACITY_STEP: Final = Decimal("10")
BLANK_PRIORITIES: Final = 4
DEPOT_NAME: Final = "מחסן באר שבע"
DRIVER_ACCOUNTS: Final = tuple(f"driver-{n}@dispatchflow.test" for n in range(1, 6))
"""The seeded Driver accounts the driver form picks, one per driver, in its order (#181)."""
PLATE_RANGE: Final = range(10_000_000, 100_000_000)
"""Eight-digit plates, written `123-45-678` as Israel's are."""
ISRAEL: Final = ZoneInfo("Asia/Jerusalem")
DATE_COLUMN: Final = TABLE_A1_COLUMNS.index("date")
CSV_DATE_FORMAT: Final = "%d/%m/%Y"
TIME_FORMAT: Final = "%H:%M"
ORDERS_FILE: Final = "orders.csv"
FLEET_FILE: Final = "fleet.json"
LOCATIONS_FILE: Final = "locations.json"
STUB_PREFIX: Final = "demo-day"
COMMITTED_DAY: Final = Path("demo")
"""The committed day, from `src/research`, where the command runs."""
DEFAULT_OUT: Final = Path("../../data/demo")
"""Where a re-dated day goes by default: the root `data/`, which git ignores."""
DEFAULT_MAPPINGS: Final = Path("../../infra/deploy/wiremock/mappings/demo-day")


@dataclass(frozen=True)
class DemoDay:
    """A demo day: #159's day with the demo's fleet, its vehicles' plates, and its blank priorities.

    Raises:
        ValueError: When the plates aren't one per vehicle.
    """

    day: SyntheticDay
    plates: tuple[str, ...]
    blank_priorities: frozenset[str]

    def __post_init__(self) -> None:
        """Refuses plates that aren't one per vehicle."""
        if len(self.plates) != len(self.day.vehicles):
            raise ValueError(
                f"{len(self.plates)} plates for {len(self.day.vehicles)} vehicles: give one each"
            )


class PastDateError(ValueError):
    """Raised when the day's date is before today in Israel (BR-116, BR-118)."""


def tomorrow_in_israel(now: datetime) -> date:
    """The day after the date in Israel at the moment, which must carry its zone (ADR-088)."""
    return now.astimezone(ISRAEL).date() + timedelta(days=1)


def refuse_a_past_date(day_date: date, now: datetime) -> None:
    """Refuses a date before today in Israel.

    Raises:
        PastDateError: When the date is in the past, naming it and today.
    """
    today = now.astimezone(ISRAEL).date()
    if day_date < today:
        raise PastDateError(f"{day_date} is in the past: today in Israel is {today}")


def generate_demo_day(addresses: Sequence[Address], day_date: date) -> DemoDay:
    """Draws the demo day from the addresses, with the demo's seed and parameters.

    Args:
        addresses: Distinct addresses, as `read_addresses` returns them, in a fixed order. Those the
            core would cut a detail from, and those sent as the text of one before them, are passed
            over.
        day_date: The orders' and the roster's date.

    Returns:
        The day.

    Raises:
        NotEnoughAddressesError: When too few addresses are left for the orders and the depot.
    """
    usable: list[Address] = []
    sent: set[str] = set()
    for address in addresses:
        text = normalize(address.text)
        if text not in sent and not holds_a_door_detail(address.text):
            sent.add(text)
            usable.append(address)
    day = generate(usable, DayParameters(day_date, DEMO_ORDERS, DEMO_VEHICLES), DEMO_SEED)
    capacity_kg = _capacity(sum((order.weight_kg for order in day.orders), Decimal(0)))
    capacity_l = _capacity(sum((order.volume_l for order in day.orders), Decimal(0)))
    depot = replace(day.depot, name=DEPOT_NAME)
    vehicles = tuple(
        replace(
            v, capacity_kg=capacity_kg, capacity_l=capacity_l, start_depot=depot, end_depot=depot
        )
        for v in day.vehicles
    )
    drivers = tuple(
        replace(driver, default_vehicle=vehicle)
        for driver, vehicle in zip(day.drivers, vehicles, strict=True)
    )
    draws = random.Random(DEMO_SEED)
    defaults = [order.reference for order in day.orders if order.priority == DEFAULT_PRIORITY]
    blank = frozenset(draws.sample(defaults, min(BLANK_PRIORITIES, len(defaults))))
    plates = tuple(_plate(number) for number in draws.sample(PLATE_RANGE, len(vehicles)))
    demo = replace(day, depot=depot, vehicles=vehicles, drivers=drivers)
    return DemoDay(demo, plates, blank)


def write_demo_day(demo: DemoDay, folder: Path) -> None:
    """Writes the day's three files into the folder, created when missing.

    Raises:
        OSError: When a file can't be written.
    """
    folder.mkdir(parents=True, exist_ok=True)
    write_csv(demo.day, folder / ORDERS_FILE, blank_priorities=demo.blank_priorities)
    _write_json(folder / FLEET_FILE, _fleet(demo))
    places = [
        {
            "reference": order.reference,
            "address": order.address.text,
            "latitude": order.address.latitude,
            "longitude": order.address.longitude,
        }
        for order in demo.day.orders
    ]
    _write_json(folder / LOCATIONS_FILE, places)


def redate(source: Path, target: Path, day_date: date) -> None:
    """Copies a day's three files, changing only the CSV's date column and the roster's date.

    The target may be the source, which re-dates the day in place.

    Raises:
        OSError: When a file can't be read or written.
        KeyError: When the fleet file holds no roster date.
    """
    with (source / ORDERS_FILE).open(encoding=ENCODING, newline="") as file:
        header, *rows = list(csv.reader(file))
    fleet = json.loads((source / FLEET_FILE).read_text(encoding="utf-8"))
    locations = (source / LOCATIONS_FILE).read_text(encoding="utf-8")
    written = day_date.strftime(CSV_DATE_FORMAT)
    redated = [[written if i == DATE_COLUMN else cell for i, cell in enumerate(r)] for r in rows]
    fleet["roster"]["date"] = day_date.isoformat()
    target.mkdir(parents=True, exist_ok=True)
    with (target / ORDERS_FILE).open("w", encoding=ENCODING, newline="") as file:
        writer = csv.writer(file)
        writer.writerow(header)
        writer.writerows(redated)
    _write_json(target / FLEET_FILE, fleet)
    (target / LOCATIONS_FILE).write_text(locations, encoding="utf-8")


def read_places(folder: Path) -> list[Place]:
    """The day's addresses and where each stands, in the CSV's order.

    Raises:
        OSError: When the locations file can't be read.
        KeyError: When an entry lacks its address or a coordinate.
    """
    entries = json.loads((folder / LOCATIONS_FILE).read_text(encoding="utf-8"))
    return [Place(e["address"], e["longitude"], e["latitude"]) for e in entries]


def main(arguments: Sequence[str] | None = None, now: Callable[[], datetime] | None = None) -> None:
    """Re-dates the committed day, or generates a new one, then writes its stubs and says so.

    Args:
        arguments: The command line; `sys.argv`'s when None.
        now: The clock that settles tomorrow and the past; the system's when None.

    Raises:
        SystemExit: When an argument is missing or malformed, or the date is in the past.
        RuntimeError: When the extract is missing or isn't an OSM file, from pyosmium.
        NotEnoughAddressesError: When the extract holds too few addresses in the box.
        ValueError: When the doubtful address is none of the day's.
        OSError: When a file can't be read or written.
    """
    parser = _parser()
    parsed = parser.parse_args(arguments)
    moment = (now or _system_now)()
    day_date: date = parsed.date or tomorrow_in_israel(moment)
    try:
        refuse_a_past_date(day_date, moment)
    except PastDateError as error:
        parser.error(str(error))
    if parsed.generate:
        if parsed.extract is None:
            parser.error("--generate needs --extract")
        out = parsed.out or parsed.day
        demo = generate_demo_day(read_addresses(parsed.extract, BEER_SHEVA_BOX), day_date)
        write_demo_day(demo, out)
    else:
        out = parsed.out or DEFAULT_OUT
        redate(parsed.day, out, day_date)
    stubs = write_stubs(read_places(out), parsed.mappings, STUB_PREFIX, parsed.doubtful)
    print(f"wrote the demo day for {day_date} to {out}, and {stubs} stubs to {parsed.mappings}")


def _capacity(load: Decimal) -> Decimal:
    """One vehicle's share of the load times the headroom, rounded up to the step."""
    share = load * FLEET_HEADROOM / DEMO_VEHICLES / CAPACITY_STEP
    return share.to_integral_value(rounding=ROUND_CEILING) * CAPACITY_STEP


def _plate(number: int) -> str:
    digits = str(number)
    return f"{digits[:3]}-{digits[3:5]}-{digits[5:]}"


def _fleet(demo: DemoDay) -> dict[str, Any]:
    """The fleet as its forms take it, one entry per field, and the date's roster."""
    day = demo.day
    opens, closes = (moment.strftime(TIME_FORMAT) for moment in SHIFT)
    vehicles = [
        {
            "name": vehicle.name,
            "plate": plate,
            "capacityKg": int(vehicle.capacity_kg),
            "capacityLitres": int(vehicle.capacity_l),
            "startDepot": vehicle.start_depot.name,
            "endDepot": vehicle.end_depot.name,
        }
        for vehicle, plate in zip(day.vehicles, demo.plates, strict=True)
    ]
    drivers = [
        {
            "name": driver.name,
            "phone": driver.phone,
            "account": account,
            "defaultShift": {
                "start": driver.shift.start.strftime(TIME_FORMAT),
                "end": driver.shift.end.strftime(TIME_FORMAT),
            },
            "defaultVehicle": driver.default_vehicle.name,
        }
        for driver, account in zip(day.drivers, DRIVER_ACCOUNTS, strict=True)
    ]
    roster = [
        {"driver": d["account"], "vehicle": d["defaultVehicle"], "shift": d["defaultShift"]}
        for d in drivers
    ]
    return {
        "depot": {
            "name": day.depot.name,
            "location": {
                "latitude": day.depot.address.latitude,
                "longitude": day.depot.address.longitude,
            },
            "hours": {"opens": opens, "closes": closes},
        },
        "vehicles": vehicles,
        "drivers": drivers,
        "roster": {"date": day.date.isoformat(), "entries": roster},
    }


def _write_json(path: Path, value: object) -> None:
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def _system_now() -> datetime:
    return datetime.now(UTC)


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m dispatchflow_research.generator.demo_day",
        description="Re-date the committed demo day, or draw a new one, and write its Esri stubs.",
    )
    parser.add_argument(
        "--date",
        type=date.fromisoformat,
        help="YYYY-MM-DD, today or later; tomorrow in Israel by default",
    )
    parser.add_argument(
        "--day", type=Path, default=COMMITTED_DAY, help="the committed day's folder; demo/"
    )
    parser.add_argument(
        "--out",
        type=Path,
        help="the folder to write; ../../data/demo when re-dating, --day when generating",
    )
    parser.add_argument(
        "--mappings",
        type=Path,
        default=DEFAULT_MAPPINGS,
        help="the fake Esri's folder for the day's stubs",
    )
    parser.add_argument(
        "--doubtful",
        help="the one address, as the CSV holds it, that Esri answers as a partial match",
    )
    parser.add_argument(
        "--generate",
        action="store_true",
        help="draw a new day from the extract instead, for tuning only",
    )
    parser.add_argument(
        "--extract", type=Path, help="with --generate: the country's full .osm.pbf, never a clip"
    )
    return parser


if __name__ == "__main__":
    main()
