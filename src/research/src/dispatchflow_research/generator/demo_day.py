r"""The Alpha demo's day: about 60 orders and 5 vehicles in Be'er Sheva (ARD §5.2, #179).

The day lives in `src/research/demo/`, committed for a reference date, in three files:

- `orders.csv`, the orders as Table A.1's CSV, which the web app's import screen takes (FR-10);
- `fleet.json`, the fleet as values to type into the forms, one entry per field: the depot, the
  vehicles, the drivers with the seeded Driver accounts (#181), and the date's roster (FR-04 to
  FR-06, FR-54);
- `locations.json`, where each order's address stands, from which the fake Esri's stubs are written
  (#165), and the one doubtful address once #222 picks it. The CSV holds no position, as Table A.1
  has none.

By default the command re-dates the committed day: it copies the three files, changing only the
CSV's date column and the roster's date, so the addresses #222 checked stay the same whatever the
extract holds now. Run from `src/research`::

    uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]

The date is tomorrow in Israel when none is given. A date before today is refused, since an order's
date can't be in the past (BR-116) and a plan for a past date isn't solved (BR-118), and so is one
more than a year ahead, which the import refuses (BR-141). Either way the command writes one stub
per address into the fake Esri's mappings, the same for any date. With `--generate --extract <the
country's .osm.pbf>` it draws a new day from the extract instead, for tuning only, into `demo/` by
default. It checks everything before it writes anything.

**The doubtful address** belongs to the customer typed into the form on demo day, so it is in no
CSV row (#222). `--doubtful <address> --doubtful-at <lat,lon>` writes it into the written day's
`locations.json`, as an entry with `"doubtful": true` and no reference, and every later run, of
either mode, keeps it, so its stub stays partial. To commit a pick, re-date the committed day in
place: `--out demo --date <its date>`.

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

from dispatchflow_research.generator.addresses import BEER_SHEVA_BOX, Address, read_addresses
from dispatchflow_research.generator.csv_file import (
    DATE_FORMAT,
    DEFAULT_PRIORITY,
    ENCODING,
    TABLE_A1_COLUMNS,
    TIME_FORMAT,
    write_csv,
)
from dispatchflow_research.generator.day import SHIFT, DayParameters, SyntheticDay, generate
from dispatchflow_research.generator.fake_esri import (
    Place,
    check_places,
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
"""The seeded Driver accounts the driver form picks, one per driver, in its order (#181).

The core's `seeded-accounts.properties` holds them, and a test checks this copy against it.
"""
PLATE_RANGE: Final = range(10_000_000, 100_000_000)
"""Eight-digit plates, written `123-45-678` as Israel's are."""
MOST_YEARS_AHEAD: Final = 1
"""The most years after today an order's date may lie, as the core's `Order` has it (BR-141)."""
ISRAEL: Final = ZoneInfo("Asia/Jerusalem")
DATE_COLUMN: Final = TABLE_A1_COLUMNS.index("date")
ORDERS_FILE: Final = "orders.csv"
FLEET_FILE: Final = "fleet.json"
LOCATIONS_FILE: Final = "locations.json"
DOUBTFUL: Final = "doubtful"
"""The key that marks the doubtful address's entry in `locations.json`."""
STUB_PREFIX: Final = "demo-day"
COMMITTED_DAY: Final = Path("demo")
"""The committed day, from `src/research`, where the command runs."""
DEFAULT_OUT: Final = Path("../../data/demo")
"""Where a re-dated day goes by default: the root `data/`, which git ignores."""
DEFAULT_MAPPINGS: Final = Path("../../infra/deploy/wiremock/mappings/demo-day")
LF: Final = "\n"
"""Every text file is written with LF, as `.gitattributes` keeps them, on Windows too."""

type Entry = dict[str, Any]
"""One entry of `locations.json`."""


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


class DateRefusedError(ValueError):
    """Raised when the import would refuse the day's date: past (BR-116) or too far (BR-141)."""


def tomorrow_in_israel(now: datetime) -> date:
    """The day after the date in Israel at the moment, which must carry its zone (ADR-088)."""
    return now.astimezone(ISRAEL).date() + timedelta(days=1)


def latest_date(now: datetime) -> date:
    """The last date the import takes: a year after today in Israel (BR-141).

    From 29 February it is 28 February, as Java's `plusYears` gives it in the core.
    """
    today = now.astimezone(ISRAEL).date()
    try:
        return today.replace(year=today.year + MOST_YEARS_AHEAD)
    except ValueError:
        return today.replace(year=today.year + MOST_YEARS_AHEAD, day=28)


def refuse_an_unimportable_date(day_date: date, now: datetime) -> None:
    """Refuses a date before today in Israel, or more than a year after it.

    Raises:
        DateRefusedError: When the date is out of that range, naming it and the bound it crosses.
    """
    today = now.astimezone(ISRAEL).date()
    if day_date < today:
        raise DateRefusedError(f"{day_date} is in the past: today in Israel is {today}")
    latest = latest_date(now)
    if day_date > latest:
        raise DateRefusedError(
            f"{day_date} is more than a year ahead: the import takes dates up to {latest}"
        )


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


def order_entries(demo: DemoDay) -> list[Entry]:
    """The day's `locations.json` entries, one per order in the CSV's order, and no doubtful one."""
    return [
        {
            "reference": order.reference,
            "address": order.address.text,
            "latitude": order.address.latitude,
            "longitude": order.address.longitude,
        }
        for order in demo.day.orders
    ]


def with_doubtful(entries: Sequence[Entry], doubtful: Place | None) -> list[Entry]:
    """The entries with the doubtful address given in place of any they hold; unchanged for None."""
    if doubtful is None:
        return list(entries)
    kept = [entry for entry in entries if not entry.get(DOUBTFUL, False)]
    pick = {
        "address": doubtful.address,
        "latitude": doubtful.latitude,
        "longitude": doubtful.longitude,
        DOUBTFUL: True,
    }
    return [*kept, pick]


def places_of(entries: Sequence[Entry]) -> list[Place]:
    """The places the entries name, the doubtful one marked.

    Raises:
        KeyError: When an entry lacks its address or a coordinate.
    """
    return [
        Place(e["address"], e["longitude"], e["latitude"], doubtful=e.get(DOUBTFUL, False))
        for e in entries
    ]


def read_entries(folder: Path) -> list[Entry]:
    """The folder's `locations.json` entries.

    Raises:
        OSError: When the file can't be read.
    """
    entries: list[Entry] = json.loads((folder / LOCATIONS_FILE).read_text(encoding="utf-8"))
    return entries


def read_places(folder: Path) -> list[Place]:
    """The day's addresses and where each stands, in the CSV's order, then the doubtful one.

    Raises:
        OSError: When the locations file can't be read.
        KeyError: When an entry lacks its address or a coordinate.
    """
    return places_of(read_entries(folder))


def write_demo_day(demo: DemoDay, folder: Path, entries: Sequence[Entry]) -> None:
    """Writes the day's three files into the folder, created when missing.

    Args:
        demo: The day.
        folder: Where its files go.
        entries: Its `locations.json`: `order_entries`, with a doubtful one or not.

    Raises:
        OSError: When a file can't be written.
    """
    folder.mkdir(parents=True, exist_ok=True)
    write_csv(demo.day, folder / ORDERS_FILE, blank_priorities=demo.blank_priorities)
    _write_json(folder / FLEET_FILE, _fleet(demo))
    _write_json(folder / LOCATIONS_FILE, entries)


def redate(
    source: Path, target: Path, day_date: date, entries: Sequence[Entry] | None = None
) -> None:
    """Copies a day's three files, changing only the CSV's date column and the roster's date.

    The target may be the source, which re-dates the day in place.

    Args:
        source: The day's folder.
        target: Where the re-dated day goes.
        day_date: The new date.
        entries: The `locations.json` to write in place of the source's, as `with_doubtful` gives
            it; the source's is copied as it is for None.

    Raises:
        OSError: When a file can't be read or written.
        KeyError: When the fleet file holds no roster date.
    """
    with (source / ORDERS_FILE).open(encoding=ENCODING, newline="") as file:
        header, *rows = list(csv.reader(file))
    fleet = json.loads((source / FLEET_FILE).read_text(encoding="utf-8"))
    locations = (source / LOCATIONS_FILE).read_text(encoding="utf-8")
    written = day_date.strftime(DATE_FORMAT)
    redated = [[written if i == DATE_COLUMN else cell for i, cell in enumerate(r)] for r in rows]
    fleet["roster"]["date"] = day_date.isoformat()
    target.mkdir(parents=True, exist_ok=True)
    with (target / ORDERS_FILE).open("w", encoding=ENCODING, newline="") as file:
        writer = csv.writer(file)
        writer.writerow(header)
        writer.writerows(redated)
    _write_json(target / FLEET_FILE, fleet)
    if entries is None:
        (target / LOCATIONS_FILE).write_text(locations, encoding="utf-8", newline=LF)
    else:
        _write_json(target / LOCATIONS_FILE, entries)


def main(arguments: Sequence[str] | None = None, now: Callable[[], datetime] | None = None) -> None:
    """Re-dates the committed day, or generates a new one, then writes its stubs and says so.

    Every check runs before the first file is written, so a refused run changes nothing.

    Args:
        arguments: The command line; `sys.argv`'s when None.
        now: The clock that settles tomorrow, the past and a year ahead; the system's when None.

    Raises:
        SystemExit: When an argument is missing, malformed or out of range, the arguments don't go
            together, or the day's places can't each have a stub.
        RuntimeError: When the extract is missing or isn't an OSM file, from pyosmium.
        NotEnoughAddressesError: When the extract holds too few addresses in the box.
        OSError: When a file can't be read or written.
    """
    parser = _parser()
    parsed = parser.parse_args(arguments)
    moment = (now or _system_now)()
    day_date: date = parsed.date or tomorrow_in_israel(moment)
    try:
        refuse_an_unimportable_date(day_date, moment)
    except DateRefusedError as error:
        parser.error(str(error))
    doubtful = _doubtful(parser, parsed.doubtful, parsed.doubtful_at)
    if parsed.generate and parsed.extract is None:
        parser.error("--generate needs --extract")
    if parsed.extract is not None and not parsed.generate:
        parser.error("--extract goes only with --generate")
    out: Path = parsed.out or (parsed.day if parsed.generate else DEFAULT_OUT)
    if parsed.generate and out.resolve() != parsed.day.resolve() and parsed.mappings is None:
        parser.error("--generate into another folder than --day needs --mappings too")
    mappings: Path = parsed.mappings or DEFAULT_MAPPINGS
    source = read_entries(parsed.day) if (parsed.day / LOCATIONS_FILE).exists() else []
    demo = None
    if parsed.generate:
        demo = generate_demo_day(read_addresses(parsed.extract, BEER_SHEVA_BOX), day_date)
        picked = [entry for entry in source if entry.get(DOUBTFUL, False)]
        entries = with_doubtful([*order_entries(demo), *picked], doubtful)
    else:
        entries = with_doubtful(source, doubtful)
    places = places_of(entries)
    try:
        check_places(places)
    except ValueError as error:
        parser.error(str(error))
    if demo is not None:
        write_demo_day(demo, out, entries)
    else:
        redate(parsed.day, out, day_date, entries if doubtful is not None else None)
    stubs = write_stubs(places, mappings, STUB_PREFIX)
    print(f"wrote the demo day for {day_date} to {out}, and {stubs} stubs to {mappings}")


def _doubtful(
    parser: argparse.ArgumentParser, address: str | None, point: str | None
) -> Place | None:
    """The doubtful address at its point, or None when neither is given; exits on anything else."""
    if address is None and point is None:
        return None
    if address is None or point is None:
        parser.error("--doubtful and --doubtful-at go together")
    try:
        latitude, longitude = (float(part) for part in point.split(","))
    except ValueError:
        parser.error(f"--doubtful-at must be LAT,LON in degrees, but is {point!r}")
    if not BEER_SHEVA_BOX.contains(longitude, latitude):
        parser.error(f"--doubtful-at {point} lies outside the OSRM extract's box")
    return Place(address, longitude, latitude, doubtful=True)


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
    text = json.dumps(value, ensure_ascii=False, indent=2) + LF
    path.write_text(text, encoding="utf-8", newline=LF)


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
        help="YYYY-MM-DD, today to a year ahead (BR-116, BR-141); tomorrow in Israel by default",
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
        help="the fake Esri's folder for the day's stubs; infra/deploy/wiremock/mappings/demo-day "
        "by default, and required with --generate into another folder than --day",
    )
    parser.add_argument(
        "--doubtful",
        help="the typed-in customer's address that Esri answers as a partial match (#222); kept "
        "in the written day's locations.json, so later runs keep it",
    )
    parser.add_argument(
        "--doubtful-at",
        metavar="LAT,LON",
        help="with --doubtful: where Esri would put that address, on its street. Not the right "
        "place #222 writes down for the drag: if they were the same, the demo would have "
        "nothing to drag",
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
