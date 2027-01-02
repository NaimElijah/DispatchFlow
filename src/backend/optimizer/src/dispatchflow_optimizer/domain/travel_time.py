"""The travel-time model: the only place bucket factors and the buffer are applied.

A leg's base duration is the road network's time from one place to another, with no time of day.
The model turns it into a travel time: the base, times a factor for the time of day, times 1 plus
the buffer, rounded up to a whole second (ADR-048).

- The factor is that of the bucket the leg departs in, such as the morning peak; outside every
  bucket it is the off-peak factor (FR-321, FR-400, FR-408).
- The buffer is a safety margin (FR-227). The validator and the ETAs include it; the objective's
  travel cost leaves it out (FR-401, FR-402).
- The solver searches with the day's highest factor and the buffer, whatever the departure
  (FR-322).

A time with factor 1 and no buffer is not rounded, so research instances keep their unrounded
Euclidean times (ADR-098, NFR-110, NFR-167).
"""

import math
from bisect import bisect_right
from dataclasses import dataclass, field
from typing import Final

from dispatchflow_optimizer.domain.errors import InvalidProblemError
from dispatchflow_optimizer.domain.indices import require_float

CEILING_SLACK: Final = 1e-6
"""Seconds subtracted before rounding up, so float64 noise never adds a second (ADR-098).

Decimal factors are inexact in float64, so a product meant to be whole can overshoot it by a few
ulps: 300 x 1.3 x 1.1 gives 429.00000000000006, which a plain ceil would make 430.
"""

_NEUTRAL_FACTOR: Final = 1.0
_NO_BUFFER: Final = 0.0
MAX_FACTOR: Final = 5.0
"""The largest travel-time factor, bucket or off-peak (BR-138). Like FR-321's 1.3, an estimate:
beyond anything calibration should find, and it refuses a typo such as 13 for 1.3.

With `MAX_BUFFER`, and a base duration of at most `MATRIX_ENTRY_MAX`, a leg's travel is at most
21,474,836,470 s, so no route's travel sum, its arc cost, passes the solver's int64 (ADR-193). Other
seconds have no such limit: a service time only has to be finite and not negative."""
MAX_BUFFER: Final = 1.0
"""The largest buffer, 100% of the factored time (BR-138)."""


@dataclass(frozen=True, slots=True)
class TravelBucket:
    """A part of the day with its own travel-time factor (FR-321).

    Attributes:
        start: The first second of the bucket, in seconds since the date's local midnight; included.
        end: The second the bucket ends at; excluded, so 07:00 to 09:30 is [07:00, 09:30) (FR-408).
        factor: What the base duration is multiplied by for a leg departing in the bucket.

    Raises:
        InvalidProblemError: If a field is no number, the bucket is empty or not finite, or the
            factor is not above 0 and at most `MAX_FACTOR` (BR-138).
    """

    start: float
    end: float
    factor: float

    def __post_init__(self) -> None:
        """Holds each field as a float; refuses an empty or endless bucket, or a bad factor."""
        start = require_float("bucket start", self.start)
        end = require_float("bucket end", self.end)
        factor = require_float("bucket factor", self.factor)
        if not (math.isfinite(start) and math.isfinite(end) and start < end):
            raise InvalidProblemError(
                f"a bucket must end after it starts, both finite: start={start}, end={end}"
            )
        _require_factor_within_limits("bucket factor", factor)
        object.__setattr__(self, "start", start)
        object.__setattr__(self, "end", end)
        object.__setattr__(self, "factor", factor)

    def contains(self, departure: float) -> bool:
        """Says whether a departure falls in the bucket, start included and end excluded."""
        return self.start <= departure < self.end


@dataclass(frozen=True, slots=True)
class TravelTimeModel:
    """Turns a leg's base duration into each travel time the domain needs (DL §10.2, ADR-048).

    - *Buffered* (`buffered_time`): the factor of the departure's bucket, with the buffer, for the
      validator and the ETAs (FR-401).
    - *Unbuffered* (`unbuffered_time`): the same factor with no buffer, for the objective's travel
      cost (FR-402).
    - The *upper bound* (`longest_buffered_time`): the day's highest factor, with the buffer, for
      the search (FR-322).
    - *Unbuffered at the highest factor* (`longest_unbuffered_time`): the bound on the travel cost,
      for the drop unit's T (BR-126).

    A leg takes the factor of the bucket it departs in, for its whole length, even if it ends
    outside that bucket (FR-400). Every method that times a leg takes a finite base time: a pair
    with no road (NaN in the matrices) is never timed, and each of those methods raises
    `InvalidProblemError` if handed one.

    Attributes:
        buckets: The day's buckets, held as a tuple sorted by start; they may not overlap, and
            every other time is off-peak.
        off_peak_factor: The factor outside every bucket.
        buffer: The safety margin, as a fraction of the factored time (FR-227).

    Raises:
        InvalidProblemError: If the buckets are not iterable, a bucket is not a `TravelBucket`,
            buckets overlap, the off-peak factor or the buffer is no number, the off-peak factor
            is not above 0 and at most `MAX_FACTOR`, or the buffer is not from 0 to `MAX_BUFFER`
            (BR-138). A method that times a leg raises it too when the leg's time is past a
            float, which only a base above about 1e307 seconds can make.
    """

    buckets: tuple[TravelBucket, ...]
    off_peak_factor: float
    buffer: float
    _starts: tuple[float, ...] = field(init=False, repr=False, compare=False)

    def __post_init__(self) -> None:
        """Sorts a copy of the buckets and refuses overlaps, a bad factor and a bad buffer."""
        try:
            buckets = tuple(self.buckets)
        except TypeError as error:
            # The type, not the value: an int of more than 4,300 digits refuses to be printed.
            raise InvalidProblemError(
                f"buckets must be a sequence of TravelBucket, not {type(self.buckets).__name__}"
            ) from error
        for index, bucket in enumerate(buckets):
            if not isinstance(bucket, TravelBucket):
                raise InvalidProblemError(f"buckets[{index}] is not a TravelBucket")
        ordered = tuple(sorted(buckets, key=lambda bucket: bucket.start))
        for earlier, later in zip(ordered, ordered[1:], strict=False):
            if later.start < earlier.end:
                raise InvalidProblemError(
                    f"buckets overlap: [{earlier.start}, {earlier.end}) and "
                    f"[{later.start}, {later.end})"
                )
        off_peak_factor = require_float("off_peak_factor", self.off_peak_factor)
        buffer = require_float("buffer", self.buffer)
        _require_factor_within_limits("off_peak_factor", off_peak_factor)
        # The negation catches NaN too.
        if not (0 <= buffer <= MAX_BUFFER):
            raise InvalidProblemError(f"buffer must be from 0 to {MAX_BUFFER:g} (BR-138): {buffer}")
        object.__setattr__(self, "off_peak_factor", off_peak_factor)
        object.__setattr__(self, "buffer", buffer)
        object.__setattr__(self, "buckets", ordered)
        object.__setattr__(self, "_starts", tuple(bucket.start for bucket in ordered))

    @classmethod
    def static(cls) -> TravelTimeModel:
        """Builds the static study's model: factor 1 everywhere and no buffer (NFR-110).

        Returns:
            A model whose every travel time is the base duration, unrounded.
        """
        return cls(buckets=(), off_peak_factor=_NEUTRAL_FACTOR, buffer=_NO_BUFFER)

    @property
    def highest_factor(self) -> float:
        """The largest factor of the day, off-peak included."""
        return max([self.off_peak_factor, *(bucket.factor for bucket in self.buckets)])

    def factor_at(self, departure: float) -> float:
        """Reads the factor of the bucket a departure falls in (FR-400, FR-408).

        Args:
            departure: The departure, in seconds since the date's local midnight.

        Returns:
            The bucket's factor, or the off-peak factor outside every bucket.
        """
        candidate = bisect_right(self._starts, departure) - 1
        if candidate >= 0 and self.buckets[candidate].contains(departure):
            return self.buckets[candidate].factor
        return self.off_peak_factor

    def buffered_time(self, base: float, departure: float) -> float:
        """The validator's and the ETAs' travel time for a leg (FR-401).

        Args:
            base: The leg's base duration in seconds.
            departure: When the leg departs, in seconds since the date's local midnight.

        Returns:
            ceil(base x factor x (1 + buffer) - CEILING_SLACK), or base itself at factor 1 with
            no buffer.
        """
        return _apply_factor_and_buffer(base, self.factor_at(departure), self.buffer)

    def unbuffered_time(self, base: float, departure: float) -> float:
        """The objective's travel cost for a leg: its bucket's factor, no buffer (FR-402).

        Args:
            base: The leg's base duration in seconds.
            departure: When the leg departs, in seconds since the date's local midnight.

        Returns:
            ceil(base x factor - CEILING_SLACK), or base itself at factor 1.
        """
        return _apply_factor_and_buffer(base, self.factor_at(departure), _NO_BUFFER)

    def longest_buffered_time(self, base: float) -> float:
        """The search's travel time for a leg, whatever its departure (FR-322).

        Args:
            base: The leg's base duration in seconds.

        Returns:
            ceil(base x highest factor x (1 + buffer) - CEILING_SLACK), or base itself when the
            highest factor is 1 and there is no buffer. For a base in whole seconds, as the
            contract sends, it is never below the same leg's buffered time at any departure.
        """
        return _apply_factor_and_buffer(base, self.highest_factor, self.buffer)

    def longest_unbuffered_time(self, base: float) -> float:
        """A leg's unbuffered time at the highest factor, which bounds its travel cost.

        The bound holds for a base in whole seconds, as the contract sends. The drop unit's T is
        this time, for the largest entry of the matrix (BR-126).

        Args:
            base: The leg's base duration in seconds.

        Returns:
            ceil(base x highest factor - CEILING_SLACK), or base itself when the highest factor
            is 1.
        """
        return _apply_factor_and_buffer(base, self.highest_factor, _NO_BUFFER)


def _apply_factor_and_buffer(base: float, factor: float, buffer: float) -> float:
    # Checked in every model, the static one included, which would otherwise hand a NaN back
    # unchanged and let it reach a comparison that silently passes.
    if not math.isfinite(base):
        raise InvalidProblemError(f"a base time must be finite; the road check comes first: {base}")
    if factor == _NEUTRAL_FACTOR and buffer == _NO_BUFFER:
        return base
    scaled = base * factor * (1 + buffer)
    if not math.isfinite(scaled):
        # Each input is finite, so only a product past a float lands here; ceil would raise a
        # bare OverflowError on it.
        raise InvalidProblemError(
            f"a travel time of {base} base seconds is past a float: factor {factor}, "
            f"buffer {buffer}"
        )
    return float(math.ceil(scaled - CEILING_SLACK))


def _require_factor_within_limits(name: str, factor: float) -> None:
    # The negation catches NaN too.
    if not (0 < factor <= MAX_FACTOR):
        raise InvalidProblemError(
            f"{name} must be above 0 and at most {MAX_FACTOR:g} (BR-138): {factor}"
        )
