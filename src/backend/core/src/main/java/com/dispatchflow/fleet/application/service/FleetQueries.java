package com.dispatchflow.fleet.application.service;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.DriverAccount;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.shared.AccountId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The register and drivers screens' queries (FR-56, FR-132, FR-193): every depot, vehicle and
 * driver record, active or retired, and the anonymized driver records. A retired record is shown so
 * it can be read, and is not offered for new plans (FR-193). It also returns the accounts the
 * driver form may pick from, which are Access's to list and Fleet's to filter (FR-06).
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class FleetQueries {

    private final FleetViews views;
    private final Accounts accounts;

    /**
     * Creates the query class.
     *
     * @param views the read models Fleet's screens read
     * @param accounts Access's list of the accounts that may drive
     */
    public FleetQueries(FleetViews views, Accounts accounts) {
        this.views = views;
        this.accounts = accounts;
    }

    /**
     * Returns the fleet register (FR-56, FR-193).
     *
     * @param actor the signed-in user acting
     * @return every depot and vehicle, with the register's version once it is stored
     */
    public RegisterView getFleetRegister(Actor actor) {
        return views.getFleetRegister();
    }

    /**
     * Returns the driver records (FR-56, FR-132, FR-193).
     *
     * @param actor the signed-in user acting
     * @return every driver record, active, retired or anonymized, in the order they were registered
     */
    public List<DriverView> listDrivers(Actor actor) {
        return views.listDrivers();
    }

    /**
     * Returns the accounts a new driver can be registered for: active, holding the Driver role, and
     * keying no driver record in any state (FR-06). Each holds its sign-in address, so it prints
     * redacted (NFR-19).
     *
     * @param actor the signed-in user acting
     * @return the accounts, in the order of their addresses' characters, as Access lists them; empty
     *     when none is free
     */
    public List<DriverAccount> listUnlinkedDriverAccounts(Actor actor) {
        Set<AccountId> linked =
                views.listDrivers().stream().map(DriverView::driver).collect(Collectors.toSet());
        return accounts.listActiveDrivers().stream()
                .filter(account -> !linked.contains(account.account()))
                .toList();
    }
}
