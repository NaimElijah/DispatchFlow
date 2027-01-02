"""Delivery dates are counted in Israel: tomorrow, and the range from today to a year ahead."""

from datetime import UTC, date, datetime

import pytest

from dispatchflow_research.order_dates import (
    DateRefusedError,
    require_delivery_date_in_range,
    tomorrow_in_israel,
)

# 23:30 on 23 December 2026 in UTC is already 01:30 on the 24th in Israel.
LATE_EVENING_UTC = datetime(2026, 12, 23, 23, 30, tzinfo=UTC)
LEAP_DAY = datetime(2028, 2, 29, 12, tzinfo=UTC)


def test_given_late_evening_in_utc_when_asked_then_tomorrow_is_counted_in_israel() -> None:
    assert tomorrow_in_israel(LATE_EVENING_UTC) == date(2026, 12, 25)


@pytest.mark.parametrize("taken", [date(2026, 12, 24), date(2027, 12, 24)])
def test_given_today_or_a_year_ahead_when_checked_then_it_is_taken(taken: date) -> None:
    require_delivery_date_in_range(taken, LATE_EVENING_UTC)


def test_given_yesterday_in_israel_when_checked_then_it_is_refused_naming_today() -> None:
    with pytest.raises(
        DateRefusedError, match="2026-12-23 is in the past: today in Israel is 2026-12-24"
    ):
        require_delivery_date_in_range(date(2026, 12, 23), LATE_EVENING_UTC)


def test_given_a_day_over_a_year_ahead_when_checked_then_it_is_refused_naming_the_limit() -> None:
    with pytest.raises(DateRefusedError, match="the core takes orders up to 2027-12-24"):
        require_delivery_date_in_range(date(2027, 12, 25), LATE_EVENING_UTC)


def test_given_29_february_when_checked_then_the_limit_is_28_february_as_in_the_core() -> None:
    require_delivery_date_in_range(date(2029, 2, 28), LEAP_DAY)
    with pytest.raises(DateRefusedError):
        require_delivery_date_in_range(date(2029, 3, 1), LEAP_DAY)
