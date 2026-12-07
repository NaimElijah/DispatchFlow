package com.dispatchflow.access.application.service.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Access's {@code Accounts} as the core wires it, answering from PostgreSQL about the accounts the
 * seed stored at startup under the {@code test} profile (ADR-133). Other tests add accounts to the
 * shared database, so a test that reads every Driver keeps to the seeded ones.
 */
@IntegrationTest
class AccountsServiceIT {

    private static final AccountId ADMIN = TestActors.admin().account();
    private static final AccountId DISPATCHER = TestActors.dispatcher().account();
    private static final List<String> DRIVER_ENTRIES =
            List.of("driver", "driver-2", "driver-3", "driver-4", "driver-5");
    private static final List<AccountId> SEEDED_DRIVERS =
            DRIVER_ENTRIES.stream().map(entry -> TestActors.of(entry).account()).toList();
    private static final AccountId UNKNOWN = AccountId.of(UUID.fromString("0193b0c0-5eed-7000-8000-0000000000ff"));

    @Autowired
    private Accounts accounts;

    @Test
    void GivenTheSeededDriver_WhenAskedWhetherItIsAnActiveDriver_ThenTrue() {
        assertThat(accounts.isActiveDriver(SEEDED_DRIVERS.getFirst())).isTrue();
    }

    @Test
    void GivenTheSeededDispatcher_WhenAskedWhetherItIsAnActiveDriver_ThenFalse() {
        assertThat(accounts.isActiveDriver(DISPATCHER)).isFalse();
    }

    @Test
    void GivenTheSeededDispatcherADriverAndTheAdmin_WhenTheActiveDriversAmongThemAreRead_ThenOnlyTheDriverComesBack() {
        AccountId driver = SEEDED_DRIVERS.get(1);

        assertThat(accounts.activeDriversAmong(List.of(DISPATCHER, driver, ADMIN)))
                .containsExactly(driver);
    }

    @Test
    void GivenTheSeededDispatcherAndAnUnknownId_WhenTheActiveDriversAmongThemAreRead_ThenNotFound() {
        assertThatThrownBy(() -> accounts.activeDriversAmong(List.of(DISPATCHER, UNKNOWN)))
                .isInstanceOfSatisfying(
                        NotFound.class, notFound -> assertThat(notFound.id()).isEqualTo(UNKNOWN.value()));
    }

    @Test
    void GivenTheSeededDrivers_WhenDriverAccountsAreReadFromPostgres_ThenEachSeededDriverComesBack() {
        List<DriverAccount> listed = accounts.activeDriverAccounts();

        assertThat(listed)
                .filteredOn(driver -> SEEDED_DRIVERS.contains(driver.account()))
                .extracting(DriverAccount::address)
                .containsExactly(
                        "driver-1@dispatchflow.test",
                        "driver-2@dispatchflow.test",
                        "driver-3@dispatchflow.test",
                        "driver-4@dispatchflow.test",
                        "driver-5@dispatchflow.test");
        assertThat(listed).isSortedAccordingTo(Comparator.comparing(DriverAccount::address));
    }
}
