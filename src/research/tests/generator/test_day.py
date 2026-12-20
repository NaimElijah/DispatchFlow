from dataclasses import replace
from datetime import date
from decimal import Decimal

import pytest

from dispatchflow_research.generator.day import (
    PHONE_RANGE,
    DayParameters,
    NotEnoughAddressesError,
    SyntheticDay,
    generate,
    national_number,
)
from tests.generator.extracts import addresses_on_a_grid

DATE = date(2026, 11, 10)
PARAMETERS = DayParameters(date=DATE, orders=40, vehicles=4)
ADDRESSES = addresses_on_a_grid(60)
MOST_KILOGRAM_DIGITS = 6
MOST_LITRE_DIGITS = 7
MOST_DECIMALS = 2


def day(seed: int = 7) -> SyntheticDay:
    return generate(ADDRESSES, PARAMETERS, seed)


def valid_quantity(value: Decimal, most_integer_digits: int) -> bool:
    """Mirrors the core's `Quantities.normalized`: positive, two decimals, bounded digits."""
    sign, digits, exponent = value.normalize().as_tuple()
    assert isinstance(exponent, int)
    decimals = max(-exponent, 0)
    return value > 0 and decimals <= MOST_DECIMALS and len(digits) - decimals <= most_integer_digits


def test_given_the_same_seed_when_generated_twice_then_the_days_are_equal() -> None:
    assert day(seed=7) == day(seed=7)


def test_given_two_seeds_when_generated_then_the_days_differ() -> None:
    first, second = day(seed=7), day(seed=8)

    assert [order.address for order in first.orders] != [order.address for order in second.orders]
    assert [order.customer_name for order in first.orders] != [
        order.customer_name for order in second.orders
    ]


def test_given_fewer_addresses_than_orders_when_generated_then_refused_with_both_counts() -> None:
    with pytest.raises(NotEnoughAddressesError, match=r"41 orders .* 40 addresses"):
        generate(ADDRESSES[:40], replace(PARAMETERS, orders=41), 7)


def test_given_a_day_when_generated_then_it_has_the_counts_asked_for_and_distinct_addresses() -> (
    None
):
    generated = day()

    assert len(generated.orders) == PARAMETERS.orders
    assert len(generated.vehicles) == PARAMETERS.vehicles
    assert len({order.address for order in generated.orders}) == PARAMETERS.orders
    assert len({order.reference for order in generated.orders}) == PARAMETERS.orders


def test_given_a_day_when_generated_then_every_weight_window_priority_and_shift_is_valid() -> None:
    generated = day()

    assert generated.date == DATE
    for order in generated.orders:
        assert valid_quantity(order.weight_kg, MOST_KILOGRAM_DIGITS), order.weight_kg
        assert valid_quantity(order.volume_l, MOST_LITRE_DIGITS), order.volume_l
        assert order.window_start < order.window_end
        assert 1 <= order.priority <= 5
        assert order.service_minutes > 0
        assert order.customer_name.strip()
    for vehicle in generated.vehicles:
        assert valid_quantity(vehicle.capacity_kg, MOST_KILOGRAM_DIGITS), vehicle.capacity_kg
        assert valid_quantity(vehicle.capacity_l, MOST_LITRE_DIGITS), vehicle.capacity_l
        assert vehicle.shift_start < vehicle.shift_end
        assert all(
            vehicle.shift_start <= order.window_start and order.window_end <= vehicle.shift_end
            for order in generated.orders
        )


def test_given_a_day_when_generated_then_every_phone_is_in_the_stated_range() -> None:
    for order in day().orders:
        assert national_number(order.phone) in PHONE_RANGE, order.phone


def test_given_a_day_when_generated_then_no_two_orders_share_a_phone() -> None:
    # 2,000 draws with repeats would share one: the chance that none does is below 1 in 10**8.
    orders = 2_000

    generated = generate(
        addresses_on_a_grid(orders), DayParameters(DATE, orders, vehicles=15), seed=7
    )

    assert len({order.phone for order in generated.orders}) == orders
