package com.dispatchflow.access.application.service.account;

import static com.dispatchflow.access.domain.account.AccountBuilder.anAccount;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import java.util.Set;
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
    private static final AccountId UNKNOWN = accountId(99);

    private final InMemoryUserAccountRepository accounts = new InMemoryUserAccountRepository();
    private final AccountsService service = new AccountsService(accounts);

    @Test
    void GivenAnActiveDriverAccount_WhenIsActiveDriver_ThenTrue() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.DRIVER));

        assertThat(service.isActiveDriver(driver.id())).isTrue();
    }

    @Test
    void GivenAnActiveAccountWithTheAdminAndDriverRoles_WhenIsActiveDriver_ThenTrue() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.ADMIN, Role.DRIVER));

        assertThat(service.isActiveDriver(driver.id())).isTrue();
    }

    @Test
    void GivenADeactivatedDriver_WhenIsActiveDriver_ThenFalse() {
        UserAccount driver = buildAndStore(deactivatedDriver(1));

        assertThat(service.isActiveDriver(driver.id())).isFalse();
    }

    @Test
    void GivenAnAnonymizedDriver_WhenIsActiveDriver_ThenFalse() {
        UserAccount driver = buildAndStore(anonymizedDriver(1));

        assertThat(service.isActiveDriver(driver.id())).isFalse();
    }

    @Test
    void GivenADispatcherWithoutTheDriverRole_WhenIsActiveDriver_ThenFalse() {
        UserAccount dispatcher = buildAndStore(account(1).withRoles(Role.DISPATCHER));

        assertThat(service.isActiveDriver(dispatcher.id())).isFalse();
    }

    @Test
    void GivenAnUnknownId_WhenIsActiveDriver_ThenNotFound() {
        buildAndStore(account(1).withRoles(Role.DRIVER));

        assertThatThrownBy(() -> service.isActiveDriver(UNKNOWN)).isInstanceOfSatisfying(NotFound.class, notFound -> {
            assertThat(notFound.kind()).isEqualTo("UserAccount");
            assertThat(notFound.id()).isEqualTo(UNKNOWN.value());
        });
    }

    @Test
    void GivenADeactivatedDriverADriverAndADispatcher_WhenActiveDriversAmong_ThenOnlyTheDriverComesBack() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.DRIVER));
        UserAccount dispatcher = buildAndStore(account(2).withRoles(Role.DISPATCHER));
        UserAccount deactivated = buildAndStore(deactivatedDriver(3));

        Set<AccountId> activeDrivers =
                service.activeDriversAmong(List.of(deactivated.id(), driver.id(), dispatcher.id()));

        assertThat(activeDrivers).containsExactly(driver.id());
    }

    @Test
    void GivenTwoActiveDrivers_WhenActiveDriversAmong_ThenBothComeBack() {
        UserAccount first = buildAndStore(account(1).withRoles(Role.DRIVER));
        UserAccount second = buildAndStore(account(2).withRoles(Role.DRIVER));

        assertThat(service.activeDriversAmong(List.of(second.id(), first.id())))
                .containsExactlyInAnyOrder(first.id(), second.id());
    }

    @Test
    void GivenTheSameIdTwice_WhenActiveDriversAmong_ThenItComesBackOnce() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.DRIVER));

        assertThat(service.activeDriversAmong(List.of(driver.id(), driver.id())))
                .containsExactly(driver.id());
    }

    @Test
    void GivenADriverAskedBeforeAndAfterAnother_WhenActiveDriversAmong_ThenEachComesBackOnce() {
        UserAccount repeated = buildAndStore(account(1).withRoles(Role.DRIVER));
        UserAccount other = buildAndStore(account(2).withRoles(Role.DRIVER));

        assertThat(service.activeDriversAmong(List.of(repeated.id(), other.id(), repeated.id())))
                .containsExactlyInAnyOrder(repeated.id(), other.id());
    }

    @Test
    void GivenNoActiveDriverAmongTheIds_WhenActiveDriversAmong_ThenTheSetIsEmpty() {
        UserAccount dispatcher = buildAndStore(account(1).withRoles(Role.DISPATCHER));
        UserAccount anonymized = buildAndStore(anonymizedDriver(2));

        assertThat(service.activeDriversAmong(List.of(dispatcher.id(), anonymized.id())))
                .isEmpty();
    }

    @Test
    void GivenNoIds_WhenActiveDriversAmong_ThenTheSetIsEmpty() {
        buildAndStore(account(1).withRoles(Role.DRIVER));

        assertThat(service.activeDriversAmong(List.of())).isEmpty();
    }

    @Test
    void GivenAnUnknownId_WhenActiveDriversAmong_ThenNotFound() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.DRIVER));

        assertThatThrownBy(() -> service.activeDriversAmong(List.of(driver.id(), UNKNOWN)))
                .isInstanceOfSatisfying(NotFound.class, notFound -> {
                    assertThat(notFound.kind()).isEqualTo("UserAccount");
                    assertThat(notFound.id()).isEqualTo(UNKNOWN.value());
                });
    }

    @Test
    void GivenTwoUnknownIds_WhenActiveDriversAmong_ThenNotFoundNamesTheFirstAsked() {
        UserAccount driver = buildAndStore(account(1).withRoles(Role.DRIVER));
        AccountId firstUnknown = accountId(98);

        assertThatThrownBy(() -> service.activeDriversAmong(List.of(firstUnknown, driver.id(), UNKNOWN)))
                .isInstanceOfSatisfying(
                        NotFound.class, notFound -> assertThat(notFound.id()).isEqualTo(firstUnknown.value()));
    }

    @Test
    void
            GivenTwoActiveDriversAnAdminAndADeactivatedDriver_WhenDriverAccountsAreRead_ThenOnlyTheTwoActiveDriversComeBackInAddressOrder() {
        UserAccount zoe = buildAndStore(account(1, "zoe.driver@example.com").withRoles(Role.DRIVER));
        buildAndStore(account(2, "admin@example.com").withRoles(Role.ADMIN));
        buildAndStore(deactivatedDriver(3));
        UserAccount avi = buildAndStore(account(4, "avi.driver@example.com").withRoles(Role.DRIVER));

        assertThat(service.listActiveDrivers())
                .containsExactly(
                        new DriverAccount(avi.id(), "avi.driver@example.com"),
                        new DriverAccount(zoe.id(), "zoe.driver@example.com"));
    }

    @Test
    void GivenAnAnonymizedDriver_WhenDriverAccountsAreRead_ThenItIsLeftOut() {
        UserAccount active =
                buildAndStore(account(1, "active.driver@example.com").withRoles(Role.DRIVER));
        buildAndStore(anonymizedDriver(2));

        assertThat(service.listActiveDrivers())
                .containsExactly(new DriverAccount(active.id(), "active.driver@example.com"));
    }

    @Test
    void GivenNoDriverAccount_WhenDriverAccountsAreRead_ThenTheListIsEmpty() {
        buildAndStore(account(1).withRoles(Role.DISPATCHER));

        assertThat(service.listActiveDrivers()).isEmpty();
    }

    private UserAccount buildAndStore(AccountBuilder builder) {
        UserAccount account = builder.build();
        accounts.addSaved(account);
        return account;
    }

    private static AccountBuilder account(int n) {
        return account(n, "user" + n + "@example.com");
    }

    private static AccountBuilder account(int n, String address) {
        return anAccount().withId(accountId(n)).withEmail(EmailAddress.parse(address));
    }

    private static AccountBuilder deactivatedDriver(int n) {
        return account(n).withRoles(Role.DRIVER).withState(new AccountState.Deactivated(DEACTIVATED));
    }

    private static AccountBuilder anonymizedDriver(int n) {
        return account(n).withRoles(Role.DRIVER).withState(new AccountState.Anonymized(DEACTIVATED, ANONYMIZED));
    }

    private static AccountId accountId(int n) {
        return AccountId.of(new UUID(0x0193b0c0_5eed_7000L, 0x8000_0000_0000_0000L | n));
    }
}
