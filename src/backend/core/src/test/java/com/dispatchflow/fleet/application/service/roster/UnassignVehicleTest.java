package com.dispatchflow.fleet.application.service.roster;

import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.DriverNotRostered;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Recording that a rostered driver drives no vehicle on a date (FR-54, FR-79), against in-memory
 * fakes and the real audit log: the choice is stored as set, and a date nobody rostered answers that
 * the driver is not on it, storing nothing.
 */
class UnassignVehicleTest {

    private static final DeliveryDate DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;

    private final RosterFixtures fixtures = new RosterFixtures();

    @Test
    void GivenADriverDrivingAVehicle_WhenUnassigned_ThenTheyDriveNoneAsAChoiceMade() {
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster()
                .withDriverDriving(DANA, DayRosterBuilder.V1)
                .build());

        Version version = fixtures.unassignVehicle()
                .unassign(fixtures.dispatcher, DATE.value(), DANA, Optional.of(Version.of(0)));

        assertThat(version).isEqualTo(Version.of(1));
        assertThat(fixtures.rosters.find(DATE).orElseThrow().entryOf(DANA))
                .map(RosterEntry::vehicle)
                .contains(new RosterVehicle.NoVehicle());
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(fixtures.appended.onlyRecord().records())
                .containsExactly(fixtures.storedRosterOn(DATE), NamedRecord.of(DANA));
        assertThat(fixtures.appended.onlyRecord().at()).isEqualTo(RosterFixtures.NOW);
    }

    @Test
    void GivenADateWithNoRoster_WhenUnassignVehicle_ThenDriverNotRostered() {
        assertRefused(
                () -> fixtures.unassignVehicle().unassign(fixtures.dispatcher, DATE.value(), DANA, Optional.empty()),
                new DriverNotRostered(DANA));

        assertThat(fixtures.rosters.find(DATE)).isEmpty();
        assertThat(fixtures.appended.onlyRecord().outcome())
                .isEqualTo(AuditOutcome.refused(new DriverNotRostered(DANA)));
        assertThat(fixtures.appended.onlyRecord().records()).containsExactly(NamedRecord.of(DANA));
    }

    @Test
    void GivenYesterdaysRoster_WhenUnassignVehicle_ThenDateInPast() {
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster()
                .on(yesterday)
                .withDriverDriving(DANA, DayRosterBuilder.V1)
                .build());

        assertRefused(
                () -> fixtures.unassignVehicle()
                        .unassign(fixtures.dispatcher, yesterday.value(), DANA, Optional.of(Version.of(0))),
                new DateInPast(yesterday));

        assertThat(fixtures.rosters.storedVersion(yesterday)).contains(Version.of(0));
        assertThat(fixtures.appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.refused(new DateInPast(yesterday)));
        assertThat(fixtures.appended.onlyRecord().records()).containsExactly(NamedRecord.of(DANA));
    }

    /** The contract answers a stale version before it refuses a past date. */
    @Test
    void GivenYesterdaysRosterAndAStaleIfMatch_WhenUnassignVehicle_ThenStaleVersion() {
        DeliveryDate yesterday = DeliveryDate.of(RosterFixtures.TODAY.minusDays(1));
        fixtures.rosters.addSaved(
                DayRosterBuilder.aRoster().on(yesterday).withDriver(DANA).build());

        assertThatThrownBy(() -> fixtures.unassignVehicle()
                        .unassign(fixtures.dispatcher, yesterday.value(), DANA, Optional.of(Version.of(7))))
                .isInstanceOf(StaleVersion.class);
    }

    @Test
    void GivenAStaleIfMatch_WhenUnassignVehicle_ThenStaleVersion() {
        fixtures.rosters.addSaved(DayRosterBuilder.aRoster()
                .withDriverDriving(DANA, DayRosterBuilder.V1)
                .build());

        assertThatThrownBy(() -> fixtures.unassignVehicle()
                        .unassign(fixtures.dispatcher, DATE.value(), DANA, Optional.of(Version.of(7))))
                .isInstanceOf(StaleVersion.class);

        assertThat(fixtures.rosters.storedVersion(DATE)).contains(Version.of(0));
        assertThat(fixtures.rosters.find(DATE).orElseThrow().entryOf(DANA))
                .map(RosterEntry::vehicle)
                .contains(new RosterVehicle.Assigned(DayRosterBuilder.V1));
    }
}
