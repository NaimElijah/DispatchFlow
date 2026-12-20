"""A synthetic order day: a pure function of real addresses, parameters and a seed (FR-45, NFR-62).

No document decides the distributions, so these constants do, and a study states them by naming the
commit it ran:

- an order's window is one of `WINDOW_TEMPLATES`, drawn evenly: three four-hour windows and the
  whole working day;
- its weight is drawn evenly from 0.50 to 25.00 kg and its volume from 1.00 to 60.00 litres, both in
  whole hundredths, so each passes the core's `Weight` and `Volume` (BR-50, ADR-061);
- its service takes 3 to 10 minutes, drawn evenly;
- its priority is drawn by `PRIORITY_WEIGHTS`: mostly the default, 3, as BR-53 sets it;
- its customer's name comes from Faker's `he_IL` names;
- its phone is drawn evenly from `PHONE_RANGE` (NFR-207), and no two orders of a day share one,
  since a shared phone is a sign of a duplicate customer (FR-212, FR-318);
- every vehicle has `VEHICLE_CAPACITY_KG` and `VEHICLE_CAPACITY_L`, and works `SHIFT`, which holds
  every window, on the day's date (ADR-088).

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
may send to them (NFR-206). Decided on #159, 2026-12-11.
"""
LOCAL_PHONE_DIGITS: Final = 10
"""A local Israeli mobile number: a trunk 0 and nine digits."""
HUNDREDTHS: Final = 2
REFERENCE_PREFIX: Final = "SYN-"
FAKER_LOCALE: Final = "he_IL"


@dataclass(frozen=True)
class DayParameters:
    """What a day holds: its date and how many orders and vehicles."""

    date: date
    orders: int
    vehicles: int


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
class SyntheticVehicle:
    """One vehicle: its name, its capacities and its shift on the day's date."""

    name: str
    capacity_kg: Decimal
    capacity_l: Decimal
    shift_start: time
    shift_end: time


@dataclass(frozen=True)
class SyntheticDay:
    """A day's orders and vehicles, on one date in Israel local time (ADR-088)."""

    date: date
    orders: tuple[SyntheticOrder, ...]
    vehicles: tuple[SyntheticVehicle, ...]


class NotEnoughAddressesError(ValueError):
    """Raised when a day asks for more orders than there are distinct addresses to put them at."""


def generate(addresses: Sequence[Address], parameters: DayParameters, seed: int) -> SyntheticDay:
    """Builds a day, each order at a different address drawn from the ones given.

    Args:
        addresses: Distinct addresses, as `read_addresses` returns them, in a fixed order.
        parameters: The date and the counts.
        seed: Drives every draw, so the same arguments give the same day.

    Returns:
        The day.

    Raises:
        NotEnoughAddressesError: When there are fewer addresses than orders.
        ValueError: When there are more orders than phones in `PHONE_RANGE`.
    """
    if len(addresses) < parameters.orders:
        raise NotEnoughAddressesError(
            f"a day of {parameters.orders} orders needs as many distinct addresses, "
            f"but only {len(addresses)} addresses were given"
        )
    draws = random.Random(seed)
    names = Faker(FAKER_LOCALE)
    names.seed_instance(seed)
    places = draws.sample(list(addresses), parameters.orders)
    phones = draws.sample(PHONE_RANGE, parameters.orders)
    orders = tuple(
        _order(number, address, phone, draws, names)
        for number, (address, phone) in enumerate(zip(places, phones, strict=True), 1)
    )
    vehicles = tuple(
        SyntheticVehicle(f"V{number:02d}", VEHICLE_CAPACITY_KG, VEHICLE_CAPACITY_L, *SHIFT)
        for number in range(1, parameters.vehicles + 1)
    )
    return SyntheticDay(parameters.date, orders, vehicles)


def national_number(phone: str) -> int:
    """A local phone's national significant number: its digits without the trunk 0."""
    return int("".join(character for character in phone if character.isdigit()))


def _order(
    number: int, address: Address, phone: int, draws: random.Random, names: Faker
) -> SyntheticOrder:
    window_start, window_end = draws.choice(WINDOW_TEMPLATES)
    return SyntheticOrder(
        reference=f"{REFERENCE_PREFIX}{number:04d}",
        customer_name=names.name(),
        address=address,
        phone=_phone(phone),
        window_start=window_start,
        window_end=window_end,
        weight_kg=_hundredths(draws.randint(*WEIGHT_HUNDREDTHS_KG)),
        volume_l=_hundredths(draws.randint(*VOLUME_HUNDREDTHS_L)),
        service_minutes=draws.randint(*SERVICE_MINUTES),
        priority=draws.choices(list(PRIORITY_WEIGHTS), weights=list(PRIORITY_WEIGHTS.values()))[0],
    )


def _phone(number: int) -> str:
    digits = f"{number:0{LOCAL_PHONE_DIGITS}d}"
    return f"{digits[:3]}-{digits[3:]}"


def _hundredths(count: int) -> Decimal:
    return Decimal(count).scaleb(-HUNDREDTHS)
