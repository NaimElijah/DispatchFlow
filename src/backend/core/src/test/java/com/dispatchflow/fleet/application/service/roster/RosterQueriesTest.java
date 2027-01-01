package com.dispatchflow.fleet.application.service.roster;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.port.out.FixedFleetViews;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.DayRosterBuilder;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.fleet.domain.roster.Shift;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The roster screen's query (FR-54, ADR-062), over a fixed read model and fixed accounts: a line the
 * driver record calls active says {@code NOT_A_DRIVER} once Access answers the account is no active
 * driver, and a retired record's line keeps its own status, without asking Access.
 */
class RosterQueriesTest {

    private static final DeliveryDate DATE = DayRosterBuilder.ORDINARY_DAY;
    private static final AccountId DANA = DayRosterBuilder.DANA;
    private static final AccountId OMER = DayRosterBuilder.OMER;

    private final FixedFleetViews views = new FixedFleetViews();
    private final FixedAccounts accounts = new FixedAccounts();
    private final RosterQueries queries = new RosterQueries(views, accounts);

    @Test
    void GivenAnAccountThatLostTheDriverRole_WhenTheRosterIsRead_ThenItsLineIsNotADriver() {
        views.withRoster(roster(line(DANA, DriverStatusFact.ACTIVE), line(OMER, DriverStatusFact.ACTIVE)));
        accounts.addActiveDriver(DANA, "dana@dispatchflow.test").addAccountWithoutDriverRole(OMER);

        RosterView read = queries.getRoster(TestActors.dispatcher(), DATE.value());

        assertThat(read.entries())
                .extracting(RosterView.Line::status)
                .containsExactly(DriverStatusFact.ACTIVE, DriverStatusFact.NOT_A_DRIVER);
        assertThat(read.version()).contains(Version.of(3));
    }

    /** The test sets up no account, so asking Access about the retired driver would fail. */
    @Test
    void GivenARetiredDriversLine_WhenTheRosterIsRead_ThenItStaysRetiredAndAccessIsNotAsked() {
        views.withRoster(roster(line(DANA, DriverStatusFact.RETIRED)));

        RosterView read = queries.getRoster(TestActors.dispatcher(), DATE.value());

        assertThat(read.entries()).extracting(RosterView.Line::status).containsExactly(DriverStatusFact.RETIRED);
    }

    /**
     * Beside an active line, so the query can't return early: Access is asked about the active
     * account alone (the test sets up none for the retired driver, so asking about both would
     * fail), and the unavailable vehicle stays.
     */
    @Test
    void GivenARetiredLineBesideAnActiveOneAndAnUnavailableVehicle_WhenTheRosterIsRead_ThenEachKeepsItsStatus() {
        views.withRoster(new RosterView(
                DATE,
                List.of(line(DANA, DriverStatusFact.RETIRED), line(OMER, DriverStatusFact.ACTIVE)),
                List.of(DayRosterBuilder.V2),
                Optional.of(Version.of(3))));
        accounts.addActiveDriver(OMER, "omer@dispatchflow.test");

        RosterView read = queries.getRoster(TestActors.dispatcher(), DATE.value());

        assertThat(read.entries())
                .extracting(RosterView.Line::status)
                .containsExactly(DriverStatusFact.RETIRED, DriverStatusFact.ACTIVE);
        assertThat(read.unavailableVehicles()).containsExactly(DayRosterBuilder.V2);
        assertThat(read.version()).contains(Version.of(3));
    }

    @Test
    void GivenADateNobodyRostered_WhenTheRosterIsRead_ThenItIsEmptyWithNoVersion() {
        RosterView read = queries.getRoster(TestActors.dispatcher(), DATE.value());

        assertThat(read.entries()).isEmpty();
        assertThat(read.version()).isEmpty();
    }

    private static RosterView roster(RosterView.Line... lines) {
        return new RosterView(DATE, List.of(lines), List.of(), Optional.of(Version.of(3)));
    }

    private static RosterView.Line line(AccountId driver, DriverStatusFact status) {
        return new RosterView.Line(
                new RosterEntry(
                        driver,
                        Shift.on(DATE, DayRosterBuilder.DAY_SHIFT),
                        new RosterVehicle.NotSet(),
                        Availability.AVAILABLE),
                status);
    }
}
