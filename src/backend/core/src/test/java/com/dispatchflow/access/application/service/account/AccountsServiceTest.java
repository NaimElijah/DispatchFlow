package com.dispatchflow.access.application.service.account;

import static com.dispatchflow.access.domain.account.AccountBuilder.anAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.access.application.api.AccountStanding;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.access.application.port.out.InMemoryUserAccountRepository;
import com.dispatchflow.access.domain.account.AccountBuilder;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Access's answer on whether accounts may drive, and the list of accounts that may, against an
 * in-memory fake of the accounts (DL §2.2, FR-06, FR-175, BR-20): an account is an active driver
 * only while it is active and holds the Driver role, and an ID no account has is not found.
 */
class AccountsServiceTest {

    private static final Instant DEACTIVATED = Instant.parse("2026-01-04T08:00:00Z");
    private static final Instant ANONYMIZED = Instant.parse("2027-02-01T08:00:00Z");
    private static final AccountId UNKNOWN = id(99);

    private final InMemoryUserAccountRepository accounts = new InMemoryUserAccountRepository();
    private final AccountsService service = new AccountsService(accounts);

    @Test
    void GivenAnActiveDriverAccount_WhenStandingOf_ThenItIsAnActiveDriver() {
        UserAccount driver = held(account(1).withRoles(Role.DRIVER));

        assertThat(service.standingOf(driver.id())).isEqualTo(new AccountStanding(driver.id(), true));
    }

    @Test
    void GivenAnActiveAccountWithTheAdminAndDriverRoles_WhenStandingOf_ThenItIsAnActiveDriver() {
        UserAccount driver = held(account(1).withRoles(Role.ADMIN, Role.DRIVER));

        assertThat(service.standingOf(driver.id())).isEqualTo(new AccountStanding(driver.id(), true));
    }

    @Test
    void GivenADeactivatedDriver_WhenStandingOf_ThenItIsNotAnActiveDriver() {
        UserAccount driver = held(deactivatedDriver(1));

        assertThat(service.standingOf(driver.id())).isEqualTo(new AccountStanding(driver.id(), false));
    }

    @Test
    void GivenAnAnonymizedDriver_WhenStandingOf_ThenItIsNotAnActiveDriver() {
        UserAccount driver = held(anonymizedDriver(1));

        assertThat(service.standingOf(driver.id())).isEqualTo(new AccountStanding(driver.id(), false));
    }

    @Test
    void GivenADispatcherWithoutTheDriverRole_WhenStandingOf_ThenItIsNotAnActiveDriver() {
        UserAccount dispatcher = held(account(1).withRoles(Role.DISPATCHER));

        assertThat(service.standingOf(dispatcher.id())).isEqualTo(new AccountStanding(dispatcher.id(), false));
    }

    @Test
    void GivenAnUnknownId_WhenStandingOf_ThenNotFound() {
        held(account(1).withRoles(Role.DRIVER));

        assertThatThrownBy(() -> service.standingOf(UNKNOWN)).isInstanceOfSatisfying(NotFound.class, notFound -> {
            assertThat(notFound.kind()).isEqualTo("UserAccount");
            assertThat(notFound.id()).isEqualTo(UNKNOWN.value());
        });
    }

    @Test
    void GivenThreeAccounts_WhenStandingsOf_ThenOneStandingEachInTheOrderAsked() {
        UserAccount driver = held(account(1).withRoles(Role.DRIVER));
        UserAccount dispatcher = held(account(2).withRoles(Role.DISPATCHER));
        UserAccount deactivated = held(deactivatedDriver(3));

        List<AccountStanding> standings = service.standingsOf(List.of(deactivated.id(), driver.id(), dispatcher.id()));

        assertThat(standings)
                .containsExactly(
                        new AccountStanding(deactivated.id(), false),
                        new AccountStanding(driver.id(), true),
                        new AccountStanding(dispatcher.id(), false));
    }

    @Test
    void GivenTheSameIdTwice_WhenStandingsOf_ThenItIsAnsweredEachTime() {
        UserAccount driver = held(account(1).withRoles(Role.DRIVER));

        assertThat(service.standingsOf(List.of(driver.id(), driver.id())))
                .containsExactly(new AccountStanding(driver.id(), true), new AccountStanding(driver.id(), true));
    }

    @Test
    void GivenNoIds_WhenStandingsOf_ThenNoStandings() {
        held(account(1).withRoles(Role.DRIVER));

        assertThat(service.standingsOf(List.of())).isEmpty();
    }

    @Test
    void GivenAnUnknownId_WhenStandingsOf_ThenNotFound() {
        UserAccount driver = held(account(1).withRoles(Role.DRIVER));

        assertThatThrownBy(() -> service.standingsOf(List.of(driver.id(), UNKNOWN)))
                .isInstanceOfSatisfying(NotFound.class, notFound -> {
                    assertThat(notFound.kind()).isEqualTo("UserAccount");
                    assertThat(notFound.id()).isEqualTo(UNKNOWN.value());
                });
    }

    @Test
    void GivenTwoUnknownIds_WhenStandingsOf_ThenNotFoundNamesTheFirstAsked() {
        UserAccount driver = held(account(1).withRoles(Role.DRIVER));
        AccountId secondUnknown = id(98);

        assertThatThrownBy(() -> service.standingsOf(List.of(secondUnknown, driver.id(), UNKNOWN)))
                .isInstanceOfSatisfying(
                        NotFound.class, notFound -> assertThat(notFound.id()).isEqualTo(secondUnknown.value()));
    }

    @Test
    void
            GivenTwoActiveDriversAnAdminAndADeactivatedDriver_WhenDriverAccountsAreRead_ThenOnlyTheTwoActiveDriversComeBackInAddressOrder() {
        UserAccount zoe = held(account(1, "zoe.driver@example.com").withRoles(Role.DRIVER));
        held(account(2, "admin@example.com").withRoles(Role.ADMIN));
        held(deactivatedDriver(3));
        UserAccount avi = held(account(4, "avi.driver@example.com").withRoles(Role.DRIVER));

        assertThat(service.activeDriverAccounts())
                .containsExactly(
                        new DriverAccount(avi.id(), "avi.driver@example.com"),
                        new DriverAccount(zoe.id(), "zoe.driver@example.com"));
    }

    @Test
    void GivenAnAnonymizedDriver_WhenDriverAccountsAreRead_ThenItIsLeftOut() {
        UserAccount active = held(account(1, "active.driver@example.com").withRoles(Role.DRIVER));
        held(anonymizedDriver(2));

        assertThat(service.activeDriverAccounts())
                .containsExactly(new DriverAccount(active.id(), "active.driver@example.com"));
    }

    @Test
    void GivenNoDriverAccount_WhenDriverAccountsAreRead_ThenTheListIsEmpty() {
        held(account(1).withRoles(Role.DISPATCHER));

        assertThat(service.activeDriverAccounts()).isEmpty();
    }

    private UserAccount held(AccountBuilder builder) {
        UserAccount account = builder.build();
        accounts.holding(account);
        return account;
    }

    private static AccountBuilder account(int n) {
        return account(n, "user" + n + "@example.com");
    }

    private static AccountBuilder account(int n, String address) {
        return anAccount().withId(id(n)).withEmail(EmailAddress.parse(address));
    }

    private static AccountBuilder deactivatedDriver(int n) {
        return account(n).withRoles(Role.DRIVER).withState(new AccountState.Deactivated(DEACTIVATED));
    }

    private static AccountBuilder anonymizedDriver(int n) {
        return account(n).withRoles(Role.DRIVER).withState(new AccountState.Anonymized(DEACTIVATED, ANONYMIZED));
    }

    private static AccountId id(int n) {
        return AccountId.of(new UUID(0x0193b0c0_5eed_7000L, 0x8000_0000_0000_0000L | n));
    }
}
