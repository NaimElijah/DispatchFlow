"""The `Stopwatch` port over the monotonic clock (ADR-131, NFR-175).

The domain bans `time` and the use cases read no clock of their own, so this adapter is the one
place a solve's search is timed.
"""

import time
from collections.abc import Callable


class MonotonicLap:
    """A lap started at one reading of its clock."""

    def __init__(self, clock: Callable[[], float]) -> None:
        """Starts the lap at the clock's current reading.

        Args:
            clock: Seconds on a clock that never goes back.
        """
        self._clock = clock
        self._started = clock()

    def elapsed(self) -> float:
        """Returns the seconds since the lap started."""
        return self._clock() - self._started


class MonotonicStopwatch:
    """Starts laps on a monotonic clock, `time.perf_counter` unless a test gives its own."""

    def __init__(self, clock: Callable[[], float] = time.perf_counter) -> None:
        """Holds the clock the laps read.

        Args:
            clock: Seconds on a clock that never goes back; a test passes a fake one.
        """
        self._clock = clock

    def start(self) -> MonotonicLap:
        """Starts a lap.

        Returns:
            The lap, whose elapsed time runs from now.
        """
        return MonotonicLap(self._clock)
