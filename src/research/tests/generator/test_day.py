"""`generate_day` repeats a day from its seed, keeps the core's limits and refuses bad counts.

The core isn't run: `is_valid_quantity` copies its rule for weights and volumes.
"""

import re
from dataclasses import replace
from datetime import date
from decimal import Decimal

import pytest
from faker import Faker

from dispatchflow_research.generator.day import (
    FAKER_LOCALE,
    PHONE_RANGE,
    SERVICE_MINUTES,
    VEHICLE_CAPACITY_KG,
    VEHICLE_CAPACITY_L,
    VOLUME_HUNDREDTHS_L,
    WEIGHT_HUNDREDTHS_KG,
    DayParameters,
    NotEnoughAddressesError,
    SyntheticDay,
    generate_day,
)
from tests.generator.extracts import addresses_on_one_street

DATE = date(2026, 11, 10)
PARAMETERS = DayParameters(date=DATE, order_count=40, vehicle_count=4)
ADDRESSES = addresses_on_one_street(60)
MOST_KILOGRAM_DIGITS = 6
MOST_LITRE_DIGITS = 7
MOST_DECIMALS = 2


def day(seed: int = 7) -> SyntheticDay:
    return generate_day(ADDRESSES, PARAMETERS, seed)


def phones(generated: SyntheticDay) -> list[str]:
    """Every phone of a day, the customers' and then the drivers'."""
    return [order.phone for order in generated.orders] + [
        driver.phone for driver in generated.drivers
    ]


def is_valid_quantity(value: Decimal, most_integer_digits: int) -> bool:
    """Mirrors the core's `Quantities.normalizeOrRefuse`: positive, two decimals, bounded digits."""
    exponent = value.normalize().as_tuple().exponent
    assert isinstance(exponent, int)
    integer_digits = max(value.adjusted() + 1, 0)
    return value > 0 and -exponent <= MOST_DECIMALS and integer_digits <= most_integer_digits


def test_given_the_same_seed_when_generated_twice_then_the_days_are_equal() -> None:
    assert day(seed=7) == day(seed=7)


def test_given_two_seeds_when_generated_then_the_days_differ() -> None:
    first, second = day(seed=7), day(seed=8)

    assert [order.address for order in first.orders] != [order.address for order in second.orders]
    assert [order.customer_name for order in first.orders] != [
        order.customer_name for order in second.orders
    ]


def test_given_two_seeds_when_generated_then_no_reference_is_in_both_days() -> None:
    first, second = day(seed=7), day(seed=8)

    assert first.orders[0].reference == "SYN-7-0001"
    assert {order.reference for order in first.orders}.isdisjoint(
        order.reference for order in second.orders
    )


def test_given_fewer_addresses_than_orders_when_generated_then_refused_with_both_counts() -> None:
    with pytest.raises(NotEnoughAddressesError, match=r"40 orders .* 41 .* 40 addresses"):
        generate_day(ADDRESSES[:40], PARAMETERS, 7)


def test_given_one_address_more_than_orders_when_generated_then_the_depot_gets_one() -> None:
    generated = generate_day(ADDRESSES[:41], PARAMETERS, 7)

    assert {generated.depot.address, *(order.address for order in generated.orders)} == set(
        ADDRESSES[:41]
    )


def test_given_more_people_than_phones_when_generated_then_refused_with_both_counts() -> None:
    parameters = replace(PARAMETERS, order_count=len(PHONE_RANGE), vehicle_count=1)

    with pytest.raises(ValueError, match=r"100001 phones, .* 100000"):
        generate_day(ADDRESSES, parameters, 7)


@pytest.mark.parametrize("field", ["order_count", "vehicle_count"])
@pytest.mark.parametrize("count", [0, -1])
def test_given_a_count_below_one_when_parameters_are_made_then_refused_naming_it(
    field: str, count: int
) -> None:
    counts = {"order_count": 3, "vehicle_count": 3, field: count}

    with pytest.raises(ValueError, match=f"{field} must be at least 1, but is {count}"):
        DayParameters(date=DATE, **counts)


def test_given_fakers_shared_random_when_a_day_is_generated_then_it_is_left_alone() -> None:
    others = Faker(FAKER_LOCALE)
    Faker.seed(99)
    expected = others.name()
    Faker.seed(99)

    day()

    assert others.name() == expected


def test_given_a_day_when_generated_then_it_has_the_counts_asked_for_and_distinct_addresses() -> (
    None
):
    generated = day()

    assert len(generated.orders) == PARAMETERS.order_count
    assert len(generated.vehicles) == PARAMETERS.vehicle_count
    assert len({order.address for order in generated.orders}) == PARAMETERS.order_count
    assert len({order.reference for order in generated.orders}) == PARAMETERS.order_count


def test_given_a_day_when_generated_then_vehicles_start_and_end_at_a_depot_no_order_has() -> None:
    generated = day()

    assert generated.depot.address in ADDRESSES
    assert generated.depot.address not in {order.address for order in generated.orders}
    for vehicle in generated.vehicles:
        assert vehicle.start_depot == vehicle.end_depot == generated.depot


def test_given_a_day_when_generated_then_each_vehicle_has_a_driver_working_that_date() -> None:
    generated = day()

    assert [driver.default_vehicle for driver in generated.drivers] == list(generated.vehicles)
    assert len(set(generated.vehicles)) == PARAMETERS.vehicle_count
    for driver in generated.drivers:
        assert driver.name.strip()
        assert driver.shift.date == DATE
        assert all(
            driver.shift.start <= order.window_start and order.window_end <= driver.shift.end
            for order in generated.orders
        )


def test_given_a_day_when_generated_then_every_weight_window_and_priority_is_valid() -> None:
    generated = day()

    assert generated.date == DATE
    for order in generated.orders:
        assert is_valid_quantity(order.weight_kg, MOST_KILOGRAM_DIGITS), order.weight_kg
        assert is_valid_quantity(order.volume_l, MOST_LITRE_DIGITS), order.volume_l
        assert order.window_start < order.window_end
        assert 1 <= order.priority <= 5
        assert order.service_minutes > 0
        assert order.customer_name.strip()
    for vehicle in generated.vehicles:
        assert is_valid_quantity(vehicle.capacity_kg, MOST_KILOGRAM_DIGITS), vehicle.capacity_kg
        assert is_valid_quantity(vehicle.capacity_l, MOST_LITRE_DIGITS), vehicle.capacity_l


def test_given_the_cores_digit_limit_when_a_round_number_passes_it_then_it_is_refused() -> None:
    assert is_valid_quantity(Decimal("999999.99"), MOST_KILOGRAM_DIGITS)
    assert not is_valid_quantity(Decimal("1000000"), MOST_KILOGRAM_DIGITS)


def test_given_the_stated_ranges_when_their_ends_are_checked_then_each_passes_the_cores_rules() -> (
    None
):
    for hundredths in WEIGHT_HUNDREDTHS_KG:
        assert is_valid_quantity(Decimal(hundredths) / 100, MOST_KILOGRAM_DIGITS), hundredths
    for hundredths in VOLUME_HUNDREDTHS_L:
        assert is_valid_quantity(Decimal(hundredths) / 100, MOST_LITRE_DIGITS), hundredths
    assert is_valid_quantity(VEHICLE_CAPACITY_KG, MOST_KILOGRAM_DIGITS)
    assert is_valid_quantity(VEHICLE_CAPACITY_L, MOST_LITRE_DIGITS)
    assert 0 < SERVICE_MINUTES[0] <= SERVICE_MINUTES[1]


def test_given_a_day_when_generated_then_every_phone_is_in_the_range_nfr_207_states() -> None:
    for phone in phones(day()):
        assert re.fullmatch(r"050-00\d{5}", phone), phone


def test_given_a_day_when_generated_then_no_customer_or_driver_shares_a_phone() -> None:
    # 2,000 draws with repeats would share one: the chance that none does is below 1 in 10**8.
    orders, vehicles = 2_000, 15

    generated = generate_day(
        addresses_on_one_street(orders + 1), DayParameters(DATE, orders, vehicles), seed=7
    )

    assert len(set(phones(generated))) == orders + vehicles
