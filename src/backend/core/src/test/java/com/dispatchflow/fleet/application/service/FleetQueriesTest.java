package com.dispatchflow.fleet.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.access.application.api.FixedAccounts;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.fleet.domain.register.FleetRegisterBuilder;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The accounts a new driver can be registered for (FR-06), against fakes of Fleet's read models and
 * Access's accounts: those that key no driver record, in the order Access lists them.
 */
class FleetQueriesTest {

    private static final AccountId FIRST = accountId(1);
    private static final AccountId SECOND = accountId(2);
    private static final AccountId THIRD = accountId(3);

    @Test
    void
            GivenTwoActiveDriverAccountsAndOneWithADriverRecord_WhenUnlinkedAccountsAreListed_ThenOnlyTheOtherOneIsListed() {
        FixedAccounts accounts =
                new FixedAccounts().addActiveDriver(FIRST, "a@example.test").addActiveDriver(SECOND, "b@example.test");

        assertThat(unlinkedDriverAccounts(accounts, driverView(FIRST, new DriverStatus.Active())))
                .containsExactly(new DriverAccount(SECOND, "b@example.test"));
    }

    @Test
    void GivenSeveralFreeAccounts_WhenUnlinkedAccountsAreListed_ThenTheyKeepAccesssOrder() {
        FixedAccounts accounts = new FixedAccounts()
                .addActiveDriver(THIRD, "a@example.test")
                .addActiveDriver(SECOND, "b@example.test")
                .addActiveDriver(FIRST, "c@example.test");

        assertThat(unlinkedDriverAccounts(accounts, driverView(SECOND, new DriverStatus.Active())))
                .extracting(DriverAccount::account)
                .containsExactly(THIRD, FIRST);
    }

    @Test
    void GivenEveryDriverAccountHasARecord_WhenUnlinkedAccountsAreListed_ThenTheListIsEmpty() {
        FixedAccounts accounts =
                new FixedAccounts().addActiveDriver(FIRST, "a@example.test").addActiveDriver(SECOND, "b@example.test");

        assertThat(unlinkedDriverAccounts(
                        accounts,
                        driverView(FIRST, new DriverStatus.Active()),
                        driverView(SECOND, new DriverStatus.Active())))
                .isEmpty();
    }

    /** An account given the role again still keys its retired record, so it can't be registered. */
    @Test
    void GivenARetiredDriverWhoseAccountMayDriveAgain_WhenUnlinkedAccountsAreListed_ThenItIsLeftOut() {
        FixedAccounts accounts = new FixedAccounts().addActiveDriver(FIRST, "a@example.test");
        DriverStatus retired = new DriverStatus.Retired(Instant.parse("2027-06-01T08:00:00Z"));

        assertThat(unlinkedDriverAccounts(accounts, driverView(FIRST, retired))).isEmpty();
    }

    @Test
    void GivenAnAnonymizedDriverWhoseAccountMayDriveAgain_WhenUnlinkedAccountsAreListed_ThenItIsLeftOut() {
        FixedAccounts accounts = new FixedAccounts().addActiveDriver(FIRST, "a@example.test");
        DriverStatus anonymized = new DriverStatus.Anonymized(Optional.empty(), Instant.parse("2027-06-01T08:00:00Z"));

        assertThat(unlinkedDriverAccounts(accounts, driverView(FIRST, anonymized)))
                .isEmpty();
    }

    private static List<DriverAccount> unlinkedDriverAccounts(FixedAccounts accounts, DriverView... drivers) {
        return new FleetQueries(new ListedDrivers(List.of(drivers)), accounts)
                .listUnlinkedDriverAccounts(TestActors.dispatcher());
    }

    /** A driver's view in this status, with a contact until they are anonymized. */
    private static DriverView driverView(AccountId account, DriverStatus status) {
        DriverContact contact = new DriverContact(DriverName.of("Dana Levi"), PhoneNumber.parse("052-345-6789"));
        return new DriverView(
                account,
                status,
                status instanceof DriverStatus.Anonymized ? Optional.empty() : Optional.of(contact),
                ShiftHours.of(LocalTime.of(8, 0), LocalTime.of(16, 0)),
                FleetRegisterBuilder.vehicleId(1),
                WeeklyShifts.none(),
                Version.of(0));
    }

    private static AccountId accountId(int n) {
        return AccountId.of(new UUID(0x0190a5e2_7175_7279L, n));
    }

    /** Fleet's read models with these drivers, and no register or roster, which no test here reads. */
    private record ListedDrivers(List<DriverView> listDrivers) implements FleetViews {

        @Override
        public RegisterView getFleetRegister() {
            throw new UnsupportedOperationException("no test here reads the register");
        }

        @Override
        public RosterView getRoster(DeliveryDate date) {
            throw new UnsupportedOperationException("no test here reads a roster");
        }
    }
}
