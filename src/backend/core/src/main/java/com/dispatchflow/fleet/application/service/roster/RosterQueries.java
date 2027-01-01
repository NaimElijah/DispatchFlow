package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.NotFound;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The roster screen's query (FR-54, FR-79): one date's shifts, vehicles, availability and each
 * driver's status, so the dispatcher sees why a rostered driver won't be planned (ADR-062,
 * FR-193). It reads the roster from {@link FleetViews}, with each driver record's state, and asks
 * Access's {@link Accounts#activeDriversAmong} once, for the drivers whose record is active: a
 * retired or anonymized record keeps its own status whatever Access answers.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RosterQueries {

    private final FleetViews views;
    private final Accounts accounts;

    /**
     * Creates the query class.
     *
     * @param views the read models Fleet's screens read
     * @param accounts Access's answer on whether each account is active and holds the Driver role
     */
    public RosterQueries(FleetViews views, Accounts accounts) {
        this.views = views;
        this.accounts = accounts;
    }

    /**
     * One date's roster.
     *
     * @param actor the signed-in user acting
     * @param date the date
     * @return the roster, empty and with no version for a date nobody rostered; a line whose record
     *     is active but whose account Access answers is no active driver says {@link
     *     DriverStatusFact#NOT_A_DRIVER}
     * @throws RuleViolation with the kernel's {@code DateOutOfRange} for a date the calendar can't
     *     hold
     * @throws NotFound when the account of a rostered driver with an active record no longer exists
     */
    public RosterView getRoster(Actor actor, LocalDate date) {
        RosterView stored = views.getRoster(DeliveryDate.of(date));
        List<AccountId> asked = stored.entries().stream()
                .filter(line -> line.status() == DriverStatusFact.ACTIVE)
                .map(line -> line.entry().driver())
                .toList();
        if (asked.isEmpty()) {
            return stored;
        }
        Set<AccountId> activeDrivers = accounts.activeDriversAmong(asked);
        List<RosterView.Line> lines = stored.entries().stream()
                .map(line -> line.status() == DriverStatusFact.ACTIVE
                                && !activeDrivers.contains(line.entry().driver())
                        ? new RosterView.Line(line.entry(), DriverStatusFact.NOT_A_DRIVER)
                        : line)
                .toList();
        return new RosterView(stored.date(), lines, stored.unavailableVehicles(), stored.version());
    }
}
