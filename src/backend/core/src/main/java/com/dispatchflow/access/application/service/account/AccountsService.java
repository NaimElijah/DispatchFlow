package com.dispatchflow.access.application.service.account;

import com.dispatchflow.access.application.api.AccountStanding;
import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.access.application.port.out.UserAccountRepository;
import com.dispatchflow.access.domain.account.AccountState;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.UserAccount;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access's implementation of {@code Accounts}: whether accounts are active and hold the Driver
 * role, which Fleet and Planning translate into their own standings, and the list of the accounts
 * that are active drivers now (DL §2.2, FR-06, FR-175, FR-302, BR-20). A deactivated or anonymized
 * account is no active driver, whatever roles it keeps.
 */
@Transactional(readOnly = true)
public class AccountsService implements Accounts {

    /** The kind a {@code NotFound} names. */
    private static final String KIND = UserAccount.class.getSimpleName();

    private static final Comparator<DriverAccount> BY_ADDRESS = Comparator.comparing(DriverAccount::address);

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
    public AccountStanding standingOf(AccountId account) {
        return accounts.get(account)
                .map(AccountsService::standing)
                .orElseThrow(() -> new NotFound(KIND, account.value()));
    }

    /**
     * {@inheritDoc}
     *
     * <p>It reads every account at once, then answers in the order asked.
     */
    @Override
    public List<AccountStanding> standingsOf(List<AccountId> asked) {
        if (asked.isEmpty()) {
            return List.of();
        }
        Map<AccountId, UserAccount> found =
                accounts.getAll(asked).stream().collect(Collectors.toMap(UserAccount::id, Function.identity()));
        return asked.stream()
                .map(id -> {
                    UserAccount account = found.get(id);
                    if (account == null) {
                        throw new NotFound(KIND, id.value());
                    }
                    return standing(account);
                })
                .toList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The order is set here, not by the database, whose collation would sort by its locale's
     * rules.
     */
    @Override
    public List<DriverAccount> activeDriverAccounts() {
        return accounts.activeHoldersOf(Role.DRIVER).stream()
                .map(holder ->
                        new DriverAccount(holder.account(), holder.address().value()))
                .sorted(BY_ADDRESS)
                .toList();
    }

    private static AccountStanding standing(UserAccount account) {
        boolean activeDriver = account.state() instanceof AccountState.Active
                && account.roles().contains(Role.DRIVER);
        return new AccountStanding(account.id(), activeDriver);
    }
}
