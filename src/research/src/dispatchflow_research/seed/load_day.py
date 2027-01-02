"""The command behind `just seed`: it loads a day to plan into a running core (ADR-221).

It adds a depot, five vehicles, a driver for each and twenty customers in Be'er Sheva, and for
one date a roster of those drivers and an order for each customer. It calls the operations the
web app's forms call, so the day passes the same rules. It is a day to develop on, never the
demo's.

Run from the repository's root, for tomorrow in Israel or the date given::

    just seed [YYYY-MM-DD]

**Only a database with no fleet, and no order on the date.** It first reads what the core holds,
and stops before it writes when it finds a depot, a vehicle, a driver or an order on the date,
or too few Driver accounts with no driver record. It doesn't look at customers, or at orders on
other dates. An account has one driver record, so a database holds one seeded day. A run that
stopped halfway isn't finished by another, so empty the database first: `just db-reset` empties
`just dev`'s, and `just core-run` starts with an empty one each time.

**The day** is `day.json`, beside this file, in the shapes of the contract's requests, without the
IDs and the date, which this fills in. Its people, phones and plates are invented. Its customers are
20 public places, never a home. Their names, addresses and positions are from OpenStreetMap,
© OpenStreetMap contributors, under the Open Database Licence
(https://opendatacommons.org/licenses/odbl/); ADR-221 counts them against ADR-219's limit. Its
vehicles are small on purpose: the orders need at least four of them, so a plan has several routes
to look at.
"""

import argparse
import json
import os
import sys
from collections.abc import Callable, Sequence
from dataclasses import dataclass, replace
from datetime import date, datetime
from http import HTTPStatus
from pathlib import Path
from typing import Final

from dispatchflow_research.order_dates import (
    DateRefusedError,
    require_delivery_date_in_range,
    system_now,
    tomorrow_in_israel,
)
from dispatchflow_research.seed.core_client import (
    Answer,
    Call,
    CoreCallError,
    JsonObject,
    Send,
    core_url_from,
    http_sender,
    require_accepted,
)

DAY_FILE: Final = Path(__file__).with_name("day.json")
PLANS_PAGE: Final = "http://localhost:5173/plans"
"""The web app's planning screen, as `just dev` and `just web-run` both serve it."""
HOW_TO_EMPTY_THE_DATABASE: Final = (
    "just seed loads one day into an empty database. Empty it with just db-reset, then just dev, "
    "or by starting just core-run again."
)


@dataclass(frozen=True)
class SeedVehicle:
    """A vehicle and the driver who takes it by default, as their requests without the IDs."""

    vehicle: JsonObject
    driver: JsonObject


@dataclass(frozen=True)
class SeedCustomer:
    """A customer, where it stands, and its one order, as their requests without the ID and date."""

    customer: JsonObject
    location: JsonObject
    order: JsonObject


@dataclass(frozen=True)
class SeedDay:
    """The day `day.json` holds."""

    depot: JsonObject
    vehicles: tuple[SeedVehicle, ...]
    customers: tuple[SeedCustomer, ...]


class SeedStoppedError(Exception):
    """Raised when the day can't be loaded; its message says why and what to do."""


def read_day(path: Path = DAY_FILE) -> SeedDay:
    """The day in the file.

    Raises:
        OSError: When the file can't be read.
        KeyError: When a part of the day is missing.
        TypeError: When a vehicle's or a customer's entry has another key, or lacks one.
    """
    day = json.loads(path.read_text(encoding="utf-8"))
    return SeedDay(
        depot=day["depot"],
        vehicles=tuple(SeedVehicle(**entry) for entry in day["vehicles"]),
        customers=tuple(SeedCustomer(**entry) for entry in day["customers"]),
    )


def load_day(day: SeedDay, day_date: date, send: Send) -> None:
    """Loads the day into the core, its roster and orders on the date, stopping at a failed call.

    Args:
        day: The day.
        day_date: The date its roster and orders are for, one the core takes an order on.
        send: What sends each call.

    Raises:
        SeedStoppedError: When the core already holds a depot, a vehicle, a driver or an order on
            the date, or has too few driver accounts, before anything is written. Also when,
            from the first write on, a call is refused or gets no usable answer, or the roster
            leaves a driver out; part of the day may then stay behind.
        CoreCallError: When a read before the first write fails, so nothing was written.
    """
    _require_no_fleet_or_orders(day_date, send)
    accounts = _list_unlinked_driver_accounts(len(day.vehicles), send)
    try:
        _load_fleet(day, accounts, send)
        _fill_roster(day_date, send)
        customer_ids = [_load_customer(customer, send) for customer in day.customers]
        for customer_id, customer in zip(customer_ids, day.customers, strict=True):
            order = {**customer.order, "customerId": customer_id, "date": day_date.isoformat()}
            _send_and_require_accepted(send, Call("placeOrder", "POST", "/orders", order))
    except CoreCallError as failed:
        raise SeedStoppedError(
            f"{failed}\nThe database may now hold part of the day. {HOW_TO_EMPTY_THE_DATABASE}"
        ) from failed


def main(
    arguments: Sequence[str] | None = None,
    now: Callable[[], datetime] | None = None,
    send: Send | None = None,
) -> None:
    """Loads the committed day onto the date and says what it loaded.

    Args:
        arguments: The command line; `sys.argv`'s when None.
        now: The clock that settles tomorrow, the past and a year ahead; the system's when None.
        send: What sends each call; HTTP to the address `core_url_from` gives when None.

    Raises:
        SystemExit: When the date or the core's address is refused, or the day can't be loaded.
    """
    parser = _parser()
    parsed = parser.parse_args(arguments)
    moment = (now or system_now)()
    day_date: date = parsed.date or tomorrow_in_israel(moment)
    try:
        require_delivery_date_in_range(day_date, moment)
    except DateRefusedError as refused:
        parser.error(str(refused))
    if send is None:
        try:
            send = http_sender(core_url_from(os.environ))
        except ValueError as malformed:
            parser.error(str(malformed))
    day = read_day()
    try:
        load_day(day, day_date, send)
    except (SeedStoppedError, CoreCallError) as stopped:
        sys.exit(str(stopped))
    print(
        f"Loaded 1 depot, {len(day.vehicles)} vehicles, {len(day.vehicles)} drivers, "
        f"{len(day.customers)} customers and {len(day.customers)} orders on {day_date}.\n"
        f"Plan it at {PLANS_PAGE}/{day_date}"
    )


def _require_no_fleet_or_orders(day_date: date, send: Send) -> None:
    """Stops when the core holds a depot, a vehicle, a driver or an order on the date.

    It doesn't look at customers. The fleet counts too: a run that failed before its first driver
    leaves only depot and vehicles.

    Raises:
        SeedStoppedError: When the core holds one of them.
        CoreCallError: When a read fails.
    """
    register = _send_and_require_accepted(
        send, Call("getFleetRegister", "GET", "/fleet/register")
    ).body
    if register["depots"] or register["vehicles"]:
        raise _already_holds_error("a fleet")
    if _send_and_require_accepted(send, Call("listDrivers", "GET", "/fleet/drivers")).body[
        "drivers"
    ]:
        raise _already_holds_error("drivers")
    if _send_and_require_accepted(
        send, Call("listOrdersOnDate", "GET", f"/orders?date={day_date}")
    ).body["orders"]:
        raise _already_holds_error(f"orders on {day_date}")


def _already_holds_error(found: str) -> SeedStoppedError:
    return SeedStoppedError(
        f"The database already holds {found}. Nothing was written. {HOW_TO_EMPTY_THE_DATABASE}"
    )


def _list_unlinked_driver_accounts(count: int, send: Send) -> list[str]:
    """The IDs of the first `count` Driver accounts with no driver record, by sign-in address.

    They are active accounts with the Driver role, seeded or not.

    Raises:
        SeedStoppedError: When there are fewer than `count`.
        CoreCallError: When the read fails.
    """
    unlinked = Call("listUnlinkedDriverAccounts", "GET", "/fleet/unlinked-driver-accounts")
    accounts = [
        account["accountId"]
        for account in _send_and_require_accepted(send, unlinked).body["accounts"]
    ]
    if len(accounts) < count:
        raise SeedStoppedError(
            f"The day has {count} drivers, but the core has {len(accounts)} accounts for them. "
            "Nothing was written. The core stores the seeded accounts when it starts under dev."
        )
    return accounts[:count]


def _load_fleet(day: SeedDay, accounts: Sequence[str], send: Send) -> None:
    """Adds the depot, the vehicles that start and end there, then a driver for each vehicle."""
    # The first depot creates the fleet register, so it sends no version (ADR-157).
    depot = Call("addDepot", "POST", "/fleet/depots", day.depot, {"If-None-Match": "*"})
    added = _send_and_require_accepted(send, depot)
    depot_id, register_version = added.body["depotId"], _require_etag(depot, added)
    vehicle_ids = []
    for entry in day.vehicles:
        vehicle = Call(
            "addVehicle",
            "POST",
            "/fleet/vehicles",
            {**entry.vehicle, "startDepotId": depot_id, "endDepotId": depot_id},
            {"If-Match": register_version},
        )
        added = _send_and_require_accepted(send, vehicle)
        register_version = _require_etag(vehicle, added)
        vehicle_ids.append(added.body["vehicleId"])
    for entry, vehicle_id, account in zip(day.vehicles, vehicle_ids, accounts, strict=True):
        driver = {**entry.driver, "accountId": account, "defaultVehicleId": vehicle_id}
        _send_and_require_accepted(send, Call("registerDriver", "POST", "/fleet/drivers", driver))


def _fill_roster(day_date: date, send: Send) -> None:
    """Fills the date's roster from the drivers' defaults, which must leave no driver out."""
    fill = Call("fillDayRoster", "POST", f"/fleet/rosters/{day_date}/fill")
    skipped = _send_and_require_accepted(send, fill).body["skipped"]
    if skipped:
        reasons = ", ".join(sorted({driver["code"] for driver in skipped}))
        raise CoreCallError(f"{fill.operation} left {len(skipped)} drivers out: {reasons}")


def _load_customer(entry: SeedCustomer, send: Send) -> str:
    """Registers a customer and places it by hand, so the day never waits for a geocoder.

    The core's geocoding job runs every 10 seconds, and may answer for the customer between the two
    calls. Its version has then moved, and placing it answers 412. One more try with the new version
    is enough: the job answers once, and the seed expects nobody else to change the customer.
    """
    register = Call("registerCustomer", "POST", "/customers", entry.customer)
    registered = _send_and_require_accepted(send, register)
    customer_id: str = registered.body["customerId"]
    place = Call(
        "placeCustomerLocation",
        "PUT",
        f"/customers/{customer_id}/location",
        entry.location,
        {"If-Match": _require_etag(register, registered)},
    )
    placed = send(place)
    if placed.status == HTTPStatus.PRECONDITION_FAILED:
        version = _find_flagged_customer_version(customer_id, send)
        if version is not None:
            placed = send(replace(place, headers={"If-Match": version}))
    require_accepted(place, placed)
    return customer_id


def _find_flagged_customer_version(customer_id: str, send: Send) -> str | None:
    """The customer's `ETag` from the flagged list, the only read that gives one; None when absent.

    The fake geocoder knows none of the day's addresses, so every customer it answers for is
    flagged. The real one may match an address exactly, which flags nothing: if that answer comes
    before the placing, the seed stops.
    """
    flagged = _send_and_require_accepted(
        send, Call("listFlaggedCustomers", "GET", "/customers/flagged")
    ).body
    for customer in flagged["customers"]:
        if customer["customerId"] == customer_id:
            etag: str = customer["etag"]
            return etag
    return None


def _send_and_require_accepted(send: Send, call: Call) -> Answer:
    return require_accepted(call, send(call))


def _require_etag(call: Call, answer: Answer) -> str:
    if answer.etag is None:
        raise CoreCallError(f"{call.operation} answered no ETag, which the next change must send")
    return answer.etag


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="just seed", description="Load a day to plan into the running core's empty database."
    )
    parser.add_argument(
        "date",
        nargs="?",
        type=date.fromisoformat,
        help="YYYY-MM-DD, today to a year ahead (BR-116, BR-141); tomorrow in Israel by default",
    )
    return parser


if __name__ == "__main__":
    main()
