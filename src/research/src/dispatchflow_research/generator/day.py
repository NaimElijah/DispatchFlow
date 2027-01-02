"""A synthetic order day: a pure function of real addresses, parameters and a seed (FR-45, NFR-62).

No document decides the distributions, so these constants do, and a study states them by naming the
commit it ran:

- an order's reference holds the seed and its number, `SYN-<seed>-0001`, so two seeds' files can be
  imported on one date (FR-211);
- an order's window is one of `WINDOW_TEMPLATES`, drawn evenly: three four-hour windows and the
  whole working day;
- its weight is drawn evenly from 0.50 to 25.00 kg and its volume from 1.00 to 60.00 litres, both in
  whole hundredths, so each passes the core's `Weight` and `Volume` (BR-50, ADR-061);
- its service takes 3 to 10 minutes, drawn evenly;
- its priority is drawn by `PRIORITY_WEIGHTS`: mostly the default, 3, as BR-53 sets it;
- its customer's name comes from Faker's `he_IL` names;
- its phone is drawn evenly from `PHONE_RANGE` (NFR-207), and nobody in a day shares one, customer
  or driver, since a shared phone is a sign of a duplicate customer (FR-212, FR-318);
- the one depot stands at an address drawn with the orders' and given to none of them;
- every vehicle starts and ends at the depot, with `VEHICLE_CAPACITY_KG` and `VEHICLE_CAPACITY_L`;
- every vehicle has one driver, named and given a phone as a customer is, who works `SHIFT`, which
  holds every window, on the day's date (ADR-088).

The capacities don't bind: 200 orders on 15 vehicles fill about a sixth of the fleet's kilograms and
a fifteenth of its litres. A study of the capacity limits needs smaller vehicles or heavier orders.

The CSV holds the orders alone. `demo_day` writes the depot, the vehicles and the drivers of its
day to `fleet.json`.

The same addresses, parameters and seed always give the same day. The seed drives one
`random.Random` and one Faker instance of this call's own, never the global ones.
"""

import random
from collections.abc import Sequence
from dataclasses import dataclass
from datetime import date, time
from decimal import Decimal
from typing import Final

from faker import Faker

from dispatchflow_research.generator.addresses import Address

WINDOW_TEMPLATES: Final = (
    (time(8, 0), time(12, 0)),
    (time(12, 0), time(16, 0)),
    (time(16, 0), time(20, 0)),
    (time(8, 0), time(20, 0)),
)
SHIFT: Final = (time(7, 0), time(21, 0))
WEIGHT_HUNDREDTHS_KG: Final = (50, 2_500)
VOLUME_HUNDREDTHS_L: Final = (100, 6_000)
SERVICE_MINUTES: Final = (3, 10)
PRIORITY_WEIGHTS: Final = {1: 5, 2: 15, 3: 60, 4: 15, 5: 5}
"""Relative weights of BR-53's priorities, 1 the highest, so 60 % of orders keep the default."""
VEHICLE_CAPACITY_KG: Final = Decimal("1000")
VEHICLE_CAPACITY_L: Final = Decimal("6000")
PHONE_RANGE: Final = range(500_000_000, 500_100_000)
"""Israeli mobile numbers 050-0000000 to 050-0099999, as national significant numbers (NFR-207).

Israel reserves no range for fiction, so these look like real numbers, and only the fake provider
may send to them (NFR-206). Decided on 2026-12-11.
"""
LOCAL_PHONE_DIGITS: Final = 10
"""A local Israeli mobile number: a trunk 0 and nine digits."""
DECIMAL_PLACES: Final = 2
DEPOT_NAME: Final = "Depot"
REFERENCE_PREFIX: Final = "SYN"
FAKER_LOCALE: Final = "he_IL"


@dataclass(frozen=True)
class DayParameters:
    """What a day holds: its date and how many orders and vehicles.

    Raises:
        ValueError: When a count is below 1, naming it.
    """

    date: date
    order_count: int
    vehicle_count: int

    def __post_init__(self) -> None:
        """Refuses a count below 1."""
        for name, count in (
            ("order_count", self.order_count),
            ("vehicle_count", self.vehicle_count),
        ):
            if count < 1:
                raise ValueError(f"{name} must be at least 1, but is {count}")


@dataclass(frozen=True)
class SyntheticOrder:
    """One order, in the values Table A.1's row holds, with the address's position for a matrix."""

    reference: str
    customer_name: str
    address: Address
    phone: str
    window_start: time
    window_end: time
    weight_kg: Decimal
    volume_l: Decimal
    service_minutes: int
    priority: int


@dataclass(frozen=True)
class SyntheticDepot:
    """The place the day's vehicles leave from and return to."""

    name: str
    address: Address


@dataclass(frozen=True)
class SyntheticVehicle:
    """One vehicle: its name, its capacities, and the depots it starts and ends at."""

    name: str
    capacity_kg: Decimal
    capacity_l: Decimal
    start_depot: SyntheticDepot
    end_depot: SyntheticDepot


@dataclass(frozen=True)
class SyntheticShift:
    """When a driver works on a date, in Israel local time (ADR-088)."""

    date: date
    start: time
    end: time


@dataclass(frozen=True)
class SyntheticDriver:
    """One driver: a name, a phone, a shift, and the vehicle they drive by default."""

    name: str
    phone: str
    shift: SyntheticShift
    default_vehicle: SyntheticVehicle


@dataclass(frozen=True)
class SyntheticDay:
    """A day's orders and fleet, on one date in Israel local time (ADR-088)."""

    date: date
    orders: tuple[SyntheticOrder, ...]
    depot: SyntheticDepot
    vehicles: tuple[SyntheticVehicle, ...]
    drivers: tuple[SyntheticDriver, ...]


class NotEnoughAddressesError(ValueError):
    """Raised when there are too few distinct addresses for a day's orders and its depot."""


def generate_day(
    addresses: Sequence[Address], parameters: DayParameters, seed: int
) -> SyntheticDay:
    """Builds a day, its orders and its depot each at a different one of the addresses.

    Args:
        addresses: Distinct addresses, as `read_addresses` returns them, in a fixed order.
        parameters: The date and the counts.
        seed: Drives every draw, so the same arguments give the same day.

    Returns:
        The day.

    Raises:
        NotEnoughAddressesError: When there are fewer addresses than orders and the depot need.
        ValueError: When the customers and drivers together outnumber the phones in `PHONE_RANGE`.
    """
    phone_count = parameters.order_count + parameters.vehicle_count
    if phone_count > len(PHONE_RANGE):
        raise ValueError(
            f"a day of {parameters.order_count} orders and {parameters.vehicle_count} drivers "
            f"needs {phone_count} phones, but the range holds {len(PHONE_RANGE)}"
        )
    address_count = parameters.order_count + 1
    if len(addresses) < address_count:
        raise NotEnoughAddressesError(
            f"a day of {parameters.order_count} orders and a depot needs {address_count} distinct "
            f"addresses, but only {len(addresses)} addresses were given"
        )
    draws = random.Random(seed)
    name_faker = Faker(FAKER_LOCALE)
    name_faker.seed_instance(seed)
    depot_address, *places = draws.sample(list(addresses), address_count)
    phones = draws.sample(PHONE_RANGE, phone_count)
    customer_phones = phones[: parameters.order_count]
    driver_phones = phones[parameters.order_count :]
    orders = tuple(
        _draw_order(f"{REFERENCE_PREFIX}-{seed}-{number:04d}", address, phone, draws, name_faker)
        for number, (address, phone) in enumerate(zip(places, customer_phones, strict=True), 1)
    )
    depot = SyntheticDepot(DEPOT_NAME, depot_address)
    vehicles = tuple(
        SyntheticVehicle(
            name=f"V{number:02d}",
            capacity_kg=VEHICLE_CAPACITY_KG,
            capacity_l=VEHICLE_CAPACITY_L,
            start_depot=depot,
            end_depot=depot,
        )
        for number in range(1, parameters.vehicle_count + 1)
    )
    shift = SyntheticShift(parameters.date, *SHIFT)
    drivers = tuple(
        SyntheticDriver(name_faker.name(), to_phone_text(phone), shift, vehicle)
        for vehicle, phone in zip(vehicles, driver_phones, strict=True)
    )
    return SyntheticDay(parameters.date, orders, depot, vehicles, drivers)


def _draw_order(
    reference: str, address: Address, phone: int, draws: random.Random, name_faker: Faker
) -> SyntheticOrder:
    window_start, window_end = draws.choice(WINDOW_TEMPLATES)
    return SyntheticOrder(
        reference=reference,
        customer_name=name_faker.name(),
        address=address,
        phone=to_phone_text(phone),
        window_start=window_start,
        window_end=window_end,
        weight_kg=_from_hundredths(draws.randint(*WEIGHT_HUNDREDTHS_KG)),
        volume_l=_from_hundredths(draws.randint(*VOLUME_HUNDREDTHS_L)),
        service_minutes=draws.randint(*SERVICE_MINUTES),
        priority=draws.choices(list(PRIORITY_WEIGHTS), weights=list(PRIORITY_WEIGHTS.values()))[0],
    )


def to_phone_text(number: int) -> str:
    """A national significant number from `PHONE_RANGE` as a local mobile number, `050-0012345`."""
    digits = f"{number:0{LOCAL_PHONE_DIGITS}d}"
    return f"{digits[:3]}-{digits[3:]}"


def _from_hundredths(count: int) -> Decimal:
    return Decimal(count).scaleb(-DECIMAL_PLACES)
