package com.dispatchflow.access.application.service.account;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access's implementation of {@code Accounts}: whether accounts are active and hold the Driver
 * role, and the list of the accounts that are active drivers now (DL §2.2, FR-06, FR-175, FR-302,
 * BR-20). Fleet combines these answers with its own records, as Planning does once publishing a
 * plan and accepting a proposal are built. A deactivated or anonymized account is no active driver,
 * whatever roles it keeps.
 */
@Transactional(readOnly = true)
public class AccountsService implements Accounts {

    /** The kind a {@code NotFound} names. */
    private static final String KIND = UserAccount.class.getSimpleName();

    private static final Comparator<DriverAccount> BY_ADDRESS = Comparator.comparing(DriverAccount::email);

    private final UserAccountRepository accounts;

    /**
     * Creates the service.
     *
     * @param accounts where accounts are kept
     */
    public AccountsService(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean isActiveDriver(AccountId account) {
        return accounts.find(account)
                .map(AccountsService::isActiveAndHoldsDriverRole)
                .orElseThrow(() -> new NotFound(KIND, account.value()));
    }

    /**
     * {@inheritDoc}
     *
     * <p>It reads the asked accounts together, then checks them in the order asked, so the error
     * names the first unknown ID in that order.
     */
    @Override
    public Set<AccountId> activeDriversAmong(List<AccountId> asked) {
        if (asked.isEmpty()) {
            return Collections.emptySet();
        }
        Map<AccountId, UserAccount> found =
                accounts.listByIds(asked).stream().collect(Collectors.toMap(UserAccount::id, Function.identity()));
        Set<AccountId> activeDrivers = new LinkedHashSet<>();
        for (AccountId id : asked) {
            UserAccount account = found.get(id);
            if (account == null) {
                throw new NotFound(KIND, id.value());
            }
            if (isActiveAndHoldsDriverRole(account)) {
                activeDrivers.add(id);
            }
        }
        return Collections.unmodifiableSet(activeDrivers);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The order is set here, not by the database, whose collation would sort by its locale's
     * rules.
     */
    @Override
    public List<DriverAccount> listActiveDrivers() {
        return accounts.listActiveAccountsWithRole(Role.DRIVER).stream()
                .map(holder ->
                        new DriverAccount(holder.account(), holder.email().value()))
                .sorted(BY_ADDRESS)
                .toList();
    }

    private static boolean isActiveAndHoldsDriverRole(UserAccount account) {
        return account.state() instanceof AccountState.Active && account.roles().contains(Role.DRIVER);
    }
}
