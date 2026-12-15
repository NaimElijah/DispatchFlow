"""The stopwatch adapter times a lap on the clock it is given (NFR-175)."""

import inspect
import time

from dispatchflow_optimizer.adapters.outbound.clock.stopwatch import MonotonicStopwatch
from dispatchflow_optimizer.application.ports import Stopwatch


class FakeClock:
    def __init__(self, *readings: float) -> None:
        self._readings = list(readings)

    def __call__(self) -> float:
        return self._readings.pop(0)


def test_given_a_clock_when_a_lap_is_read_then_its_seconds_since_the_start() -> None:
    stopwatch: Stopwatch = MonotonicStopwatch(FakeClock(100.0, 102.5, 104.0))

    lap = stopwatch.start()

    assert lap.elapsed() == 2.5
    assert lap.elapsed() == 4.0


def test_given_two_laps_when_read_then_each_runs_from_its_own_start() -> None:
    stopwatch = MonotonicStopwatch(FakeClock(10.0, 11.0, 13.0, 20.0))

    first = stopwatch.start()
    second = stopwatch.start()

    assert second.elapsed() == 2.0
    assert first.elapsed() == 10.0


def test_given_no_clock_when_built_then_it_reads_the_performance_counter() -> None:
    # time.time would pass a check on the lap's sign, but can step back when the system clock moves.
    default = inspect.signature(MonotonicStopwatch).parameters["clock"].default

    assert default is time.perf_counter
