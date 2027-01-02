r"""The Alpha demo's day: about 60 orders and 5 vehicles in Be'er Sheva (ARD §5.2).

The day lives in `src/research/demo/`, committed for a reference date, in five files:

- `orders.csv`, the orders as Table A.1's CSV, which the web app's import screen takes (FR-10), with
  one row the import rejects: `BAD_ORDER`, its priority written as `BAD_PRIORITY` (BR-53);
- `orders-fix.csv`, the same header and that one row fixed, which the presenter uploads next. Not a
  whole fixed twin: uploading the other 59 rows again would reject each as a duplicate reference
  (FR-211, ADR-172). The row keeps its reference, which a rejected row never claims (BR-137);
- `fleet.json`, the fleet as values to type into the forms, one entry per field: the depot, the
  vehicles, the drivers with the seeded Driver accounts, and the date's roster (FR-04 to
  FR-06, FR-54); and `typedIn`, the customer typed into the form on demo day with the doubtful
  address and where it really stands, for the drag (FR-63, FR-14), and the order typed for them;
- `locations.json`, where each order's address stands, from which the fake Esri's stubs are written
  (ADR-219), and the one doubtful address picked for the demo. The CSV holds no position, as
  Table A.1 has none;
- `matrix.json`, the day's OSRM matrix, which `demo_solve` writes and reads.

By default the command re-dates the committed day into the root `data/demo/`: it copies the files,
changing only the CSVs' date column and the roster's date, so the addresses checked for the demo
stay the same whatever the extract holds now. Run from `src/research`::

    uv run --locked python -m dispatchflow_research.generator.demo_day [--date YYYY-MM-DD]

The date is tomorrow in Israel when none is given. A date before today is refused, since an order's
date can't be in the past (BR-116) and a plan for a past date isn't solved (BR-118), and so is one
more than a year ahead, which the import refuses (BR-141). Every run writes one stub per address
into the fake Esri's mappings, the same for any date. With `--generate --extract <the
country's .osm.pbf>` it draws a new day from the extract instead, for tuning only, into `demo/` by
default. It checks everything before it writes anything.

**The doubtful address** belongs to the customer typed into the form on demo day, so it is in no
CSV row. `--doubtful <address> --doubtful-at <lat,lon> --doubtful-place <lat,lon>` writes it
into the written day's `locations.json`, as an entry with `"doubtful": true` and no reference, at
the point where Esri would put it, and into `fleet.json`'s `typedIn`, with the place it really
stands at. A later run that reads that folder as `--day` keeps it, until a new `--doubtful`
replaces it, so its stub stays partial. To commit a pick, re-date the committed day in place:
`--out demo --date <its date>`.

**Replacing an address** is for one that real Esri doesn't match exactly: `--replace <reference>...
--extract <the country's .osm.pbf>` gives each named row the nearest free house on a street that a
row left unnamed stands on, which may be in another town. It writes `orders.csv`, `orders-fix.csv`
for the bad row, and `locations.json`, in the day's own folder, and rewrites the stubs. It keeps
every other cell, the date and the fleet. Name every row to replace in one call, so none lends its
street to another. The day keeps to streets and towns it already uses, so a town outside the
service area never comes in. No record is kept of a house that was replaced (ADR-200), so a later
round names it with `--avoid`, or it may come back. The matrix is then stale, and `demo_solve`
refuses it until it is written again.

The fixed parameters, beyond the generator's own distributions (`day`):

- the seed, `DEMO_SEED`, and the counts, `DEMO_ORDERS` and `DEMO_VEHICLES`;
- each vehicle carries the day's weight and volume times `FLEET_HEADROOM`, shared by the vehicles
  and rounded up to `CAPACITY_STEP`, so that on the committed day four of them can't carry it and
  five can. The day's load is the typed-in order's and every row's but `HEAVY_ORDER`'s;
- `HEAVY_ORDER` weighs `HEAVY_EXCESS_KG` more than a vehicle carries, so the solve drops it for
  capacity whatever the search does (FR-144);
- the typed-in order is `TYPED_ORDER`; its customer's name and phone are drawn after the plates;
- `BLANK_PRIORITIES` orders of priority 3 have the cell blank, which means 3 (BR-53);
- the windows and the drivers' shift are the generator's, so each window lies inside the shift;
  the depot opens for that shift;
- `door` is `no` on every row, as `write_csv` writes it;
- no address the core cuts a door detail from, and no two sent as one text, so each has its stub.
"""

import argparse
import csv
import io
import json
import math
import random
import re
import sys
from collections.abc import Callable, Sequence
from dataclasses import dataclass, replace
from datetime import date, datetime, time
from decimal import ROUND_CEILING, Decimal
from pathlib import Path
from typing import Any, Final

from faker import Faker

from dispatchflow_research.generator.addresses import BEER_SHEVA_BOX, Address, read_addresses
from dispatchflow_research.generator.csv_file import (
    DATE_FORMAT,
    DEFAULT_PRIORITY,
    ENCODING,
    TABLE_A1_COLUMNS,
    TIME_FORMAT,
    write_csv,
)
from dispatchflow_research.generator.day import (
    FAKER_LOCALE,
    PHONE_RANGE,
    SHIFT,
    DayParameters,
    SyntheticDay,
    generate_day,
    to_phone_text,
)
from dispatchflow_research.generator.fake_esri import (
    Place,
    holds_a_door_detail,
    normalize_address,
    replace_stubs,
    require_places_can_have_stubs,
)
from dispatchflow_research.order_dates import (
    DateRefusedError,
    require_delivery_date_in_range,
    system_now,
    tomorrow_in_israel,
)

DEMO_SEED: Final = 179
DEMO_ORDERS: Final = 60
DEMO_VEHICLES: Final = 5
FLEET_HEADROOM: Final = Decimal("1.18")
"""How much more than the day's load the fleet carries, before the round up to `CAPACITY_STEP`.

On the committed day, after it, four vehicles carry 97 % of the weight and 95 % of the volume, and
five carry 122 % and 118 %. At 1.15 a search of 10 solutions displaced two morning orders.
At 1.20 the round up can let four vehicles carry a day's weight, so that only the
volume needs the fifth.
"""
CAPACITY_STEP: Final = Decimal("10")
BLANK_PRIORITIES: Final = 4
BAD_ORDER: Final = "SYN-179-0014"
"""The row the import rejects on demo day: spreadsheet row 15, the first order being row 2 (FR-412).

In the committed day its priority is 2, so the draw of blank priorities, made from the orders of
priority 3, can't pick it.
"""
BAD_PRIORITY: Final = 7
"""Past BR-53's 1 to 5: one cell, read and fixed at a glance."""
HEAVY_ORDER: Final = "SYN-179-0030"
HEAVY_EXCESS_KG: Final = Decimal("20")
"""How much more than a vehicle carries the heavy order weighs, so no rounding hides the drop."""
DEPOT_NAME: Final = "מחסן באר שבע"
DRIVER_ACCOUNTS: Final = tuple(f"driver-{n}@dispatchflow.test" for n in range(1, 6))
"""The seeded Driver accounts, one per driver of the day, in the order the driver form lists them.

The core's `seeded-accounts.properties` holds them, and a test checks this copy against it.
"""
PLATE_RANGE: Final = range(10_000_000, 100_000_000)
"""Eight-digit plates, written `123-45-678` as Israel's are."""
DATE_COLUMN: Final = TABLE_A1_COLUMNS.index("date")
ORDERS_FILE: Final = "orders.csv"
FIX_FILE: Final = "orders-fix.csv"
FLEET_FILE: Final = "fleet.json"
LOCATIONS_FILE: Final = "locations.json"
DOUBTFUL: Final = "doubtful"
"""The key that marks the doubtful address's entry in `locations.json`."""
TYPED_IN: Final = "typedIn"
"""The key of the typed-in customer and order in `fleet.json`."""
STUB_PREFIX: Final = "demo-day"
COMMITTED_DAY: Final = Path("demo")
"""The committed day, from `src/research`, where the command runs."""
DEFAULT_OUT: Final = Path("../../data/demo")
"""Where a re-dated day goes by default: the root `data/`, which git ignores."""
DEFAULT_MAPPINGS: Final = Path("../../infra/deploy/wiremock/mappings/demo-day")
MATRIX_FILE: Final = "matrix.json"
"""The day's OSRM matrix, which `demo_solve` writes over the day's points and reads back."""
LF: Final = "\n"
"""The line end of the JSON files, on Windows too, as `.gitattributes` keeps them.

The CSVs keep CSV's CRLF.
"""
ADDRESS_COLUMN: Final = TABLE_A1_COLUMNS.index("address")
REFERENCE_COLUMN: Final = TABLE_A1_COLUMNS.index("ref")
HOUSE_NUMBER: Final = re.compile(r"\s+\d\S*$")
"""A house number at the end of an address's first part, with any letter after it, such as `12א`."""

type Entry = dict[str, Any]
"""A JSON object of the day: a `locations.json` entry, or the typed-in address and place."""


@dataclass(frozen=True)
class TypedOrder:
    """The order the demo types into the order form, for the customer with the doubtful address."""

    reference: str
    window_start: time
    window_end: time
    weight_kg: Decimal
    volume_l: Decimal
    service_minutes: int
    priority: int


TYPED_ORDER: Final = TypedOrder(
    reference="SYN-179-0061",
    window_start=time(12, 0),
    window_end=time(16, 0),
    weight_kg=Decimal("18.50"),
    volume_l=Decimal("30.00"),
    service_minutes=6,
    priority=3,
)


@dataclass(frozen=True)
class TypedIn:
    """The customer typed into the form on demo day, and their order; the address is the pick's."""

    name: str
    phone: str
    order: TypedOrder


@dataclass(frozen=True)
class Pick:
    """The doubtful address at its stub's point, and where it really stands, for the drag.

    The two points differ: if they were the same, the demo would have nothing to drag.
    """

    esri: Place
    latitude: float
    longitude: float


@dataclass(frozen=True)
class DemoDay:
    """A generated day tuned for the demo, with its plates, blank priorities and typed-in customer.

    Raises:
        ValueError: When the plates aren't one per vehicle.
    """

    day: SyntheticDay
    plates: tuple[str, ...]
    blank_priorities: frozenset[str]
    typed_in: TypedIn

    def __post_init__(self) -> None:
        """Refuses plates that aren't one per vehicle."""
        if len(self.plates) != len(self.day.vehicles):
            raise ValueError(
                f"{len(self.plates)} plates for {len(self.day.vehicles)} vehicles: give one each"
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
        text = normalize_address(address.text)
        if text not in sent and not holds_a_door_detail(address.text):
            sent.add(text)
            usable.append(address)
    day = generate_day(usable, DayParameters(day_date, DEMO_ORDERS, DEMO_VEHICLES), DEMO_SEED)
    carried = [order for order in day.orders if order.reference != HEAVY_ORDER]
    weight = sum((o.weight_kg for o in carried), TYPED_ORDER.weight_kg)
    volume = sum((o.volume_l for o in carried), TYPED_ORDER.volume_l)
    capacity_kg, capacity_l = _capacity_per_vehicle(weight), _capacity_per_vehicle(volume)
    orders = tuple(
        replace(order, weight_kg=capacity_kg + HEAVY_EXCESS_KG)
        if order.reference == HEAVY_ORDER
        else order
        for order in day.orders
    )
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
    plates = tuple(_to_plate(number) for number in draws.sample(PLATE_RANGE, len(vehicles)))
    taken = {order.phone for order in day.orders} | {driver.phone for driver in day.drivers}
    phone = to_phone_text(draws.choice(PHONE_RANGE))
    while phone in taken:
        phone = to_phone_text(draws.choice(PHONE_RANGE))
    names = Faker(FAKER_LOCALE)
    names.seed_instance(draws.getrandbits(32))
    typed_in = TypedIn(names.name(), phone, TYPED_ORDER)
    demo = replace(day, orders=orders, depot=depot, vehicles=vehicles, drivers=drivers)
    return DemoDay(demo, plates, blank, typed_in)


def to_location_entries(demo: DemoDay) -> list[Entry]:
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


def with_doubtful_place(entries: Sequence[Entry], doubtful: Place | None) -> list[Entry]:
    """The entries with the doubtful address in place of any doubtful one; unchanged for None."""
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


def to_places(entries: Sequence[Entry]) -> list[Place]:
    """The places the entries name, the doubtful one marked.

    Raises:
        KeyError: When an entry lacks its address or a coordinate.
    """
    return [
        Place(e["address"], e["longitude"], e["latitude"], doubtful=e.get(DOUBTFUL, False))
        for e in entries
    ]


def read_location_entries(folder: Path) -> list[Entry]:
    """The folder's `locations.json` entries.

    Raises:
        OSError: When the file can't be read.
    """
    entries: list[Entry] = json.loads((folder / LOCATIONS_FILE).read_text(encoding="utf-8"))
    return entries


def read_places(folder: Path) -> list[Place]:
    """The day's addresses and where each stands: in the CSV's order, then the doubtful one, if any.

    Raises:
        OSError: When the locations file can't be read.
        KeyError: When an entry lacks its address or a coordinate.
    """
    return to_places(read_location_entries(folder))


def write_demo_day(
    demo: DemoDay, folder: Path, entries: Sequence[Entry], placed: Entry | None
) -> None:
    """Writes the day's files into the folder, created when missing; `demo_solve` adds the matrix.

    Args:
        demo: The day.
        folder: Where its files go.
        entries: Its `locations.json` entries, as `to_location_entries` gives them, with a doubtful
            one or not.
        placed: The typed-in customer's address and where it really stands, as `fleet.json` holds
            them, or None before the doubtful address is picked.

    Raises:
        OSError: When a file can't be written.
        ValueError: When `BAD_ORDER` is no order of the day or is one of its blank priorities, or a
            blank priority's reference is no priority-3 order of the day, from `write_csv`.
    """
    bad = [order for order in demo.day.orders if order.reference == BAD_ORDER]
    if len(bad) != 1 or BAD_ORDER in demo.blank_priorities:
        raise ValueError(f"{BAD_ORDER} must be one order of the day, its priority written")
    broken = tuple(
        replace(order, priority=BAD_PRIORITY) if order.reference == BAD_ORDER else order
        for order in demo.day.orders
    )
    folder.mkdir(parents=True, exist_ok=True)
    write_csv(
        replace(demo.day, orders=broken),
        folder / ORDERS_FILE,
        blank_priorities=demo.blank_priorities,
    )
    write_csv(replace(demo.day, orders=tuple(bad)), folder / FIX_FILE)
    _write_json(folder / FLEET_FILE, _to_fleet_json(demo, placed))
    _write_json(folder / LOCATIONS_FILE, entries)


def copy_with_new_date(
    source: Path,
    target: Path,
    day_date: date,
    entries: Sequence[Entry] | None = None,
    placed: Entry | None = None,
) -> None:
    """Copies a day's files, changing the date, and the locations and typed-in customer when given.

    The target may be the source, which re-dates the day in place. The matrix, which holds no date,
    is copied as it is when the source has one.

    Args:
        source: The day's folder.
        target: Where the re-dated day goes.
        day_date: The new date.
        entries: The `locations.json` to write in place of the source's, as `with_doubtful_place`
            gives it; the source's is copied as it is for None.
        placed: The typed-in customer's address and place to write into `fleet.json`, from a new
            pick; the source's are kept for None.

    Raises:
        OSError: When a file can't be read or written.
        KeyError: When the fleet file holds no roster, or, given `placed`, no typed-in customer.
    """
    written = day_date.strftime(DATE_FORMAT)
    tables = {name: _read_csv_with_date(source / name, written) for name in (ORDERS_FILE, FIX_FILE)}
    fleet = json.loads((source / FLEET_FILE).read_text(encoding="utf-8"))
    locations = (source / LOCATIONS_FILE).read_text(encoding="utf-8")
    matrix = source / MATRIX_FILE
    copied = matrix.read_text(encoding="utf-8") if matrix.exists() else None
    fleet["roster"]["date"] = day_date.isoformat()
    if placed is not None:
        fleet[TYPED_IN]["customer"].update(placed)
    target.mkdir(parents=True, exist_ok=True)
    for name, rows in tables.items():
        with (target / name).open("w", encoding=ENCODING, newline="") as file:
            csv.writer(file).writerows(rows)
    _write_json(target / FLEET_FILE, fleet)
    if entries is None:
        (target / LOCATIONS_FILE).write_text(locations, encoding="utf-8", newline=LF)
    else:
        _write_json(target / LOCATIONS_FILE, entries)
    if copied is not None:
        (target / MATRIX_FILE).write_text(copied, encoding="utf-8", newline=LF)


def to_typed_in_address(pick: Pick | None) -> Entry | None:
    """The typed-in customer's address and place as `fleet.json` holds them; None for no pick."""
    if pick is None:
        return None
    return {
        "address": pick.esri.address,
        "location": {"latitude": pick.latitude, "longitude": pick.longitude},
    }


def replace_addresses(
    entries: Sequence[Entry],
    references: Sequence[str],
    addresses: Sequence[Address],
    avoided: Sequence[str] = (),
) -> list[Entry]:
    """The entries with each named row moved to the nearest free house on a known street.

    A known street is one that a row the call doesn't name stands on, matched with its town, which
    need not be the moved row's. Rows move one at a time, in the references' order, so a later one
    never takes a house an earlier one took. Usable houses are those `generate_demo_day` would use:
    no door detail, and no text sent like one the day already holds.

    Args:
        entries: The day's `locations.json` entries.
        references: The rows to move, by their order's reference.
        addresses: The extract's addresses, as `read_addresses` returns them.
        avoided: Addresses never to use, as the extract writes them: the houses earlier rounds
            replaced. The day no longer holds them, so the nearest is often the one just left.

    Returns:
        The entries, in their order, the named ones at their new house.

    Raises:
        ValueError: When a reference is no row of the day or is named twice, an avoided address is
            none of the extract's, or no usable house stands on a known street, naming which.
    """
    twice = next((r for i, r in enumerate(references) if r in references[:i]), None)
    if twice is not None:
        raise ValueError(f"{twice} is named twice")
    in_extract = {normalize_address(address.text) for address in addresses}
    mistyped = next((text for text in avoided if normalize_address(text) not in in_extract), None)
    if mistyped is not None:
        raise ValueError(f"{mistyped} is no address of the extract")
    replaced = [dict(entry) for entry in entries]
    by_reference = {entry.get("reference"): entry for entry in replaced}
    unusable = {normalize_address(text) for text in (*(e["address"] for e in replaced), *avoided)}
    known = {
        _street_and_town(entry["address"])
        for entry in replaced
        if "reference" in entry and entry["reference"] not in references
    }
    for reference in references:
        entry = by_reference.get(reference)
        if entry is None:
            raise ValueError(f"{reference} is no row of the day")
        candidates = [
            a
            for a in addresses
            if normalize_address(a.text) not in unusable
            and not holds_a_door_detail(a.text)
            and _street_and_town(a.text) in known
        ]
        if not candidates:
            raise ValueError(f"no free house on a street of the day's is left for {reference}")
        house = min(candidates, key=lambda a: (_distance(entry, a), a.text))
        unusable.add(normalize_address(house.text))
        entry.update(address=house.text, latitude=house.latitude, longitude=house.longitude)
    return replaced


def write_replaced_addresses(folder: Path, entries: Sequence[Entry]) -> None:
    """Writes the entries' addresses into the day's CSVs, by reference, and the entries themselves.

    Every other cell stays as it is, the date included. Both CSVs are read before either is
    written, so a missing one changes nothing.

    Raises:
        OSError: When a file can't be read or written.
    """
    texts = {entry["reference"]: entry["address"] for entry in entries if "reference" in entry}
    tables = {}
    for name in (ORDERS_FILE, FIX_FILE):
        with (folder / name).open(encoding=ENCODING, newline="") as file:
            header, *rows = list(csv.reader(file))
        for row in rows:
            row[ADDRESS_COLUMN] = texts.get(row[REFERENCE_COLUMN], row[ADDRESS_COLUMN])
        tables[name] = [header, *rows]
    for name, table in tables.items():
        with (folder / name).open("w", encoding=ENCODING, newline="") as file:
            csv.writer(file).writerows(table)
    _write_json(folder / LOCATIONS_FILE, entries)


def main(arguments: Sequence[str] | None = None, now: Callable[[], datetime] | None = None) -> None:
    """Re-dates the committed day, generates a new one or replaces rows' addresses in it.

    Then it writes the day's stubs and says so.

    Every check runs before the first file is written, so a refused run changes nothing.

    Args:
        arguments: The command line; `sys.argv`'s when None.
        now: The clock that settles tomorrow, the past and a year ahead; the system's when None.

    Raises:
        SystemExit: When an argument is missing, malformed or out of range, the arguments don't go
            together, or the day's places can't each have a stub. With `--replace`, also when a
            row or an avoided address is unknown, a row is named twice, no free house is left, or
            a house's outline has no position.
        RuntimeError: When the extract is missing or isn't an OSM file, from pyosmium.
        NotEnoughAddressesError: When the extract holds too few addresses in the box.
        OSError: When a file can't be read or written.
        ValueError: With `--generate`, when a house's outline has no position, or the day drawn
            has no `BAD_ORDER` with its priority written.
        KeyError: When the day's locations or fleet file lacks a key the run reads.
    """
    parser = _parser()
    parsed = parser.parse_args(arguments)
    if parsed.replace is not None:
        _run_replace_command(parser, parsed)
        return
    if parsed.avoid is not None:
        parser.error("--avoid goes only with --replace")
    moment = (now or system_now)()
    day_date: date = parsed.date or tomorrow_in_israel(moment)
    try:
        require_delivery_date_in_range(day_date, moment)
    except DateRefusedError as error:
        parser.error(str(error))
    pick = _parse_pick(parser, parsed.doubtful, parsed.doubtful_at, parsed.doubtful_place)
    doubtful = None if pick is None else pick.esri
    if parsed.generate and parsed.extract is None:
        parser.error("--generate needs --extract")
    if parsed.extract is not None and not parsed.generate:
        parser.error("--extract goes only with --generate or --replace")
    out: Path = parsed.out or (parsed.day if parsed.generate else DEFAULT_OUT)
    if parsed.generate and out.resolve() != parsed.day.resolve() and parsed.mappings is None:
        parser.error("--generate into another folder than --day needs --mappings too")
    mappings: Path = parsed.mappings or DEFAULT_MAPPINGS
    source = read_location_entries(parsed.day) if (parsed.day / LOCATIONS_FILE).exists() else []
    demo = None
    placed = to_typed_in_address(pick)
    if parsed.generate:
        demo = generate_demo_day(read_addresses(parsed.extract, BEER_SHEVA_BOX), day_date)
        picked = [entry for entry in source if entry.get(DOUBTFUL, False)]
        entries = with_doubtful_place([*to_location_entries(demo), *picked], doubtful)
        if placed is None and (parsed.day / FLEET_FILE).exists():
            source_fleet = json.loads((parsed.day / FLEET_FILE).read_text(encoding="utf-8"))
            placed = _find_typed_in_address(source_fleet)
    else:
        entries = with_doubtful_place(source, doubtful)
    places = to_places(entries)
    try:
        require_places_can_have_stubs(places)
    except ValueError as error:
        parser.error(str(error))
    if demo is not None:
        write_demo_day(demo, out, entries, placed)
    else:
        copy_with_new_date(parsed.day, out, day_date, entries if pick is not None else None, placed)
    stubs = replace_stubs(places, mappings, STUB_PREFIX)
    print(f"wrote the demo day for {day_date} to {out}, and {stubs} stubs to {mappings}")


def _run_replace_command(parser: argparse.ArgumentParser, parsed: argparse.Namespace) -> None:
    """Moves the named rows to new houses and rewrites the stubs; exits on refusal.

    It prints each row's old and new address: a later round's `--avoid` needs them, and no file
    keeps them.
    """
    others = parsed.generate or parsed.date is not None or parsed.out is not None
    if others or any(
        p is not None for p in (parsed.doubtful, parsed.doubtful_at, parsed.doubtful_place)
    ):
        parser.error("--replace goes alone: not with --generate, --date, --out or --doubtful")
    if parsed.extract is None:
        parser.error("--replace needs --extract")
    if parsed.day.resolve() != COMMITTED_DAY.resolve() and parsed.mappings is None:
        parser.error("--replace in another folder than demo/ needs --mappings too")
    mappings: Path = parsed.mappings or DEFAULT_MAPPINGS
    try:
        before = read_location_entries(parsed.day)
        entries = replace_addresses(
            before,
            parsed.replace,
            read_addresses(parsed.extract, BEER_SHEVA_BOX),
            parsed.avoid or (),
        )
        places = to_places(entries)
        require_places_can_have_stubs(places)
    except ValueError as error:
        parser.error(str(error))
    write_replaced_addresses(parsed.day, entries)
    stubs = replace_stubs(places, mappings, STUB_PREFIX)
    for old, new in zip(before, entries, strict=True):
        if old != new:
            print(f"{old['reference']}: {old['address']} -> {new['address']}")
    print(
        f"replaced {len(parsed.replace)} addresses in {parsed.day}, and wrote {stubs} stubs to "
        f"{mappings}; write the matrix again"
    )


def _street_and_town(text: str) -> tuple[str, str]:
    """An address's street, its first part without the house number, and its town, the rest."""
    street, _, town = text.partition(",")
    return HOUSE_NUMBER.sub("", street).strip(), town.strip()


def _distance(entry: Entry, address: Address) -> float:
    """How far the address stands from the entry's point, in degrees of latitude, on a plane."""
    across = (address.longitude - entry["longitude"]) * math.cos(math.radians(entry["latitude"]))
    return math.hypot(across, address.latitude - entry["latitude"])


def _parse_pick(
    parser: argparse.ArgumentParser,
    address: str | None,
    esri_at: str | None,
    place: str | None,
) -> Pick | None:
    """The doubtful pick, or None when none of its three parts is given; exits on anything else."""
    if address is None and esri_at is None and place is None:
        return None
    if address is None or esri_at is None or place is None:
        parser.error("--doubtful, --doubtful-at and --doubtful-place go together")
    latitude, longitude = _parse_point(parser, "--doubtful-at", esri_at)
    right_latitude, right_longitude = _parse_point(parser, "--doubtful-place", place)
    if (latitude, longitude) == (right_latitude, right_longitude):
        parser.error("--doubtful-place must differ from --doubtful-at, or there is nothing to drag")
    return Pick(Place(address, longitude, latitude, doubtful=True), right_latitude, right_longitude)


def _parse_point(parser: argparse.ArgumentParser, option: str, point: str) -> tuple[float, float]:
    """The option's LAT,LON inside the OSRM extract's box; exits otherwise."""
    try:
        latitude, longitude = (float(part) for part in point.split(","))
    except ValueError:
        parser.error(f"{option} must be LAT,LON in degrees, but is {point!r}")
    if not BEER_SHEVA_BOX.contains(longitude, latitude):
        parser.error(f"{option} {point} lies outside the OSRM extract's box")
    return latitude, longitude


def _find_typed_in_address(fleet: dict[str, Any]) -> Entry | None:
    """The typed-in customer's address and place a fleet file holds, or None when it holds none."""
    customer = fleet.get(TYPED_IN, {}).get("customer", {})
    if customer.get("address") is None:
        return None
    return {"address": customer["address"], "location": customer["location"]}


def _read_csv_with_date(path: Path, written: str) -> list[list[str]]:
    """A CSV file's header and rows, each row's date cell replaced by the written date."""
    with path.open(encoding=ENCODING, newline="") as file:
        header, *rows = list(csv.reader(file))
    return [header, *([written if i == DATE_COLUMN else c for i, c in enumerate(r)] for r in rows)]


def _capacity_per_vehicle(load: Decimal) -> Decimal:
    """One vehicle's share of the load times the headroom, rounded up to the step."""
    share = load * FLEET_HEADROOM / DEMO_VEHICLES / CAPACITY_STEP
    return share.to_integral_value(rounding=ROUND_CEILING) * CAPACITY_STEP


def _to_plate(number: int) -> str:
    digits = str(number)
    return f"{digits[:3]}-{digits[3:5]}-{digits[5:]}"


def _to_fleet_json(demo: DemoDay, placed: Entry | None) -> dict[str, Any]:
    """The content of `fleet.json`: form values, the roster, and the typed-in customer and order."""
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
        TYPED_IN: _to_typed_in_json(demo.typed_in, placed),
    }


def _to_typed_in_json(typed_in: TypedIn, placed: Entry | None) -> dict[str, Any]:
    """The typed-in customer and order, as the customer form and the order form take them."""
    order = typed_in.order
    return {
        "customer": {
            "name": typed_in.name,
            "phone": typed_in.phone,
            **(placed or {"address": None, "location": None}),
        },
        "order": {
            "reference": order.reference,
            "window": {
                "start": order.window_start.strftime(TIME_FORMAT),
                "end": order.window_end.strftime(TIME_FORMAT),
            },
            "weightKg": str(order.weight_kg),
            "volumeLitres": str(order.volume_l),
            "serviceMinutes": order.service_minutes,
            "priority": order.priority,
        },
    }


def _write_json(path: Path, value: object) -> None:
    text = json.dumps(value, ensure_ascii=False, indent=2) + LF
    path.write_text(text, encoding="utf-8", newline=LF)


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m dispatchflow_research.generator.demo_day",
        description="Re-date the committed demo day, draw a new one, or replace addresses in it, "
        "and write its Esri stubs.",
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
        "by default, and required with --generate into another folder than --day, and with "
        "--replace when --day is another folder than demo/",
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
        "--doubtful-place",
        metavar="LAT,LON",
        help="with --doubtful: where the address really stands, which the presenter drags its "
        "marker to (#220); written into fleet.json's typedIn, and the matrix's last point",
    )
    parser.add_argument(
        "--generate",
        action="store_true",
        help="draw a new day from the extract instead, for tuning only",
    )
    parser.add_argument(
        "--extract",
        type=Path,
        help="with --generate or --replace: the country's full .osm.pbf, never a clip",
    )
    parser.add_argument(
        "--replace",
        nargs="+",
        metavar="REFERENCE",
        help="move each named row to the nearest free house on a street an unnamed row stands on, "
        "in --day's own files, for an address real Esri doesn't match exactly (#550); then "
        "write the matrix again",
    )
    parser.add_argument(
        "--avoid",
        nargs="+",
        metavar="ADDRESS",
        help="with --replace: the houses earlier rounds replaced, as the extract writes them, "
        "which would otherwise be free again",
    )
    return parser


if __name__ == "__main__":
    # A redirected output is cp1252 on Windows, which can't hold the Hebrew addresses it prints.
    if isinstance(sys.stdout, io.TextIOWrapper):
        sys.stdout.reconfigure(encoding="utf-8")
    main()
