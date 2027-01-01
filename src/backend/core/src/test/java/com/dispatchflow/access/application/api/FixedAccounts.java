package com.dispatchflow.access.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.application.NotFound;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Access's answers on the accounts a test names, for another module's application tests. Like the
 * real service it throws {@code NotFound} for an account nobody named; it lists the active drivers
 * in the order the test named them, which is the test's to keep in address order.
 */
public final class FixedAccounts implements Accounts {

    private final Map<AccountId, Boolean> activeDrivers = new LinkedHashMap<>();
    private final List<DriverAccount> listed = new ArrayList<>();

    /** Adds an active account that holds the Driver role and signs in with the address. */
    public FixedAccounts addActiveDriver(AccountId account, String address) {
        activeDrivers.put(account, true);
        listed.add(new DriverAccount(account, address));
        return this;
    }

    /** Adds an account that is not active, or holds no Driver role. */
    public FixedAccounts addAccountWithoutDriverRole(AccountId account) {
        activeDrivers.put(account, false);
        return this;
    }

    @Override
    public boolean isActiveDriver(AccountId account) {
        Boolean answer = activeDrivers.get(account);
        if (answer == null) {
            throw new NotFound("UserAccount", account.value());
        }
        return answer;
    }

    @Override
    public Set<AccountId> activeDriversAmong(List<AccountId> accounts) {
        Set<AccountId> active = new LinkedHashSet<>();
        for (AccountId account : accounts) {
            if (isActiveDriver(account)) {
                active.add(account);
            }
        }
        return Set.copyOf(active);
    }

    @Override
    public List<DriverAccount> listActiveDrivers() {
        return List.copyOf(listed);
    }
}
