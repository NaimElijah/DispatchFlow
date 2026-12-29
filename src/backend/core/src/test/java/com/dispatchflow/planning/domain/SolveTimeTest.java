package com.dispatchflow.planning.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.shared.DeliveryDate;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * The instant a solve's time names, which the client API writes (ADR-155): the date's midnight in
 * Israel plus the elapsed seconds, on both clock-change days and past the date's end.
 */
class SolveTimeTest {

    /** The day Israel skips 02:00 to 03:00, so 09:00 is 8 hours after midnight. */
    private static final DeliveryDate SPRING_FORWARD = DeliveryDate.of(LocalDate.of(2027, 3, 26));

    /** The day Israel repeats 01:00 to 02:00. */
    private static final DeliveryDate FALL_BACK = DeliveryDate.of(LocalDate.of(2027, 10, 31));

    @Test
    void GivenSecondsPastTheSkippedHour_WhenToInstant_ThenTheInstantCountsElapsedTime() {
        Instant nineInTheMorning = Instant.parse("2027-03-26T06:00:00Z");

        assertThat(SolveTime.of(SPRING_FORWARD, Duration.ofHours(8).toSeconds()).toInstant())
                .isEqualTo(nineInTheMorning);
    }

    @Test
    void GivenSecondsInTheRepeatedHour_WhenToInstant_ThenEachSecondNamesItsOwnInstant() {
        long firstHalfPastOne = Duration.ofMinutes(90).toSeconds();
        long secondHalfPastOne = Duration.ofMinutes(150).toSeconds();

        assertThat(SolveTime.of(FALL_BACK, firstHalfPastOne).toInstant())
                .isEqualTo(Instant.parse("2027-10-30T22:30:00Z"));
        assertThat(SolveTime.of(FALL_BACK, secondHalfPastOne).toInstant())
                .isEqualTo(Instant.parse("2027-10-30T23:30:00Z"));
    }

    @Test
    void GivenSecondsPastMidnight_WhenToInstant_ThenTheInstantFallsOnTheNextDay() {
        DeliveryDate summerDay = DeliveryDate.of(LocalDate.of(2027, 6, 15));
        Instant oneInTheMorningOfTheNextDay = Instant.parse("2027-06-15T22:00:00Z");

        assertThat(SolveTime.of(summerDay, Duration.ofHours(25).toSeconds()).toInstant())
                .isEqualTo(oneInTheMorningOfTheNextDay);
    }
}
