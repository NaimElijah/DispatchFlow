"""The delivery dates the core takes an order on, as its `Order` has them: today to a year ahead.

`demo_day` and `just seed` check the date they are given here before they write anything, so a
date the core would refuse is refused first, with the reason. Every date is a calendar day in
Israel (ADR-088), so today depends on Israel's clock, not the laptop's.
"""

from datetime import UTC, date, datetime, timedelta
from typing import Final
from zoneinfo import ZoneInfo

MOST_YEARS_AHEAD: Final = 1
"""The most years after today an order's date may lie, as the core's `Order` has it (BR-141)."""
ISRAEL: Final = ZoneInfo("Asia/Jerusalem")


class DateRefusedError(ValueError):
    """Raised when the core would refuse an order's date: past (BR-116) or too far (BR-141)."""


def system_now() -> datetime:
    """The system's clock, which a command reads when its caller gives it none."""
    return datetime.now(UTC)


def tomorrow_in_israel(now: datetime) -> date:
    """The day after the date in Israel at the moment, which must carry its zone (ADR-088)."""
    return now.astimezone(ISRAEL).date() + timedelta(days=1)


def latest_delivery_date(now: datetime) -> date:
    """The last date the core takes an order on: a year after today in Israel (BR-141).

    From 29 February it is 28 February, as Java's `plusYears` gives it in the core.
    """
    today = now.astimezone(ISRAEL).date()
    try:
        return today.replace(year=today.year + MOST_YEARS_AHEAD)
    except ValueError:
        return today.replace(year=today.year + MOST_YEARS_AHEAD, day=28)


def require_delivery_date_in_range(delivery_date: date, now: datetime) -> None:
    """Refuses a date before today in Israel, or more than a year after it.

    Raises:
        DateRefusedError: When the date is out of that range, naming it and the bound it crosses.
    """
    today = now.astimezone(ISRAEL).date()
    if delivery_date < today:
        raise DateRefusedError(f"{delivery_date} is in the past: today in Israel is {today}")
    latest = latest_delivery_date(now)
    if delivery_date > latest:
        raise DateRefusedError(
            f"{delivery_date} is more than a year ahead: the core takes orders up to {latest}"
        )
