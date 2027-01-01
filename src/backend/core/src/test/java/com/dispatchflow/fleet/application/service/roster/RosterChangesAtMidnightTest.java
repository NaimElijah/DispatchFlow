package com.dispatchflow.fleet.application.service.roster;

import static com.dispatchflow.fleet.domain.driver.DriverBuilder.aDriver;
import static com.dispatchflow.fleet.domain.register.FleetRegisterBuilder.aRegister;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A roster change that runs while the date ends in Israel (BR-142, NFR-93): whichever reading of the
 * clock midnight falls on, no success is recorded at a time after the roster's date, so the audit
 * trail never shows a dispatcher changing a past roster.
 */
class RosterChangesAtMidnightTest {

    private static final DeliveryDate DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final Instant MIDNIGHT =
            DATE.value().plusDays(1).atStartOfDay(IsraelDateTime.ZONE).toInstant();

    /** More readings than any change makes, so midnight falls before, between and after them all. */
    private static final int MOST_READINGS = 6;

    /** One of the four changes, on the date. */
    interface Change {
        void run(RosterFixtures fixtures);
    }

    /** A clock that moves on a second every time {@code now} or {@code today} reads it. */
    private static final class TickingClock implements Clock {

        private Instant next;

        private TickingClock(Instant first) {
            this.next = first;
        }

        @Override
        public Instant now() {
            Instant read = next;
            next = next.plusSeconds(1);
            return read;
        }

        @Override
        public LocalDate today() {
            return LocalDate.ofInstant(now(), IsraelDateTime.ZONE);
        }
    }

    static Stream<Arguments> changes() {
        Optional<Version> stored = Optional.of(Version.of(0));
        return Stream.of(
                Arguments.of(
                        "fill", (Change) fixtures -> fixtures.fillDayRoster().fill(fixtures.dispatcher, DATE.value())),
                Arguments.of("change a shift", (Change) fixtures -> fixtures.changeShift()
                        .change(
                                fixtures.dispatcher,
                                DATE.value(),
                                DANA,
                                LocalTime.of(9, 0),
                                LocalTime.of(17, 0),
                                stored)),
                Arguments.of("assign", (Change) fixtures -> fixtures.assignVehicle()
                        .assign(fixtures.dispatcher, DATE.value(), DANA, DayRosterBuilder.V1, stored)),
                Arguments.of("unassign", (Change) fixtures ->
                        fixtures.unassignVehicle().unassign(fixtures.dispatcher, DATE.value(), DANA, stored)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("changes")
    void GivenMidnightFallsOnAnyReadingOfTheClock_WhenARosterChanges_ThenNoSuccessIsDatedAfterItsDate(
            String name, Change change) {
        List<AuditRecord> successes = IntStream.rangeClosed(0, MOST_READINGS)
                .mapToObj(readingsBefore -> runAndGetAuditRecord(change, MIDNIGHT.minusSeconds(readingsBefore)))
                .filter(record -> record.outcome().equals(AuditOutcome.succeeded()))
                .toList();

        // Some succeed and some are refused, so midnight did fall on both sides of the rule.
        assertThat(successes).hasSizeBetween(1, MOST_READINGS);
        assertThat(successes).allSatisfy(success -> assertThat(success.at()).isBefore(MIDNIGHT));
    }

    /** The audit record a change leaves, stored or refused, when the clock's first reading is this. */
    private static AuditRecord runAndGetAuditRecord(Change change, Instant firstReading) {
        RosterFixtures fixtures = new RosterFixtures(new TickingClock(firstReading));
        fixtures.drivers.addSaved(aDriver().withId(DANA).build());
        fixtures.accounts.addActiveDriver(DANA, "dana@dispatchflow.test");
        fixtures.registers.addSaved(aRegister().withActiveVehicles(1).build());
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster().withDriver(DANA).build());
        catchThrowableOfType(RuleViolation.class, () -> change.run(fixtures));
        return fixtures.appended.onlyRecord();
    }
}
