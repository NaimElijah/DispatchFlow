package com.dispatchflow.fleet.application.port.out;

import com.dispatchflow.shared.DeliveryDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Fleet's read models as a test gives them, for application tests of the queries: a date's roster
 * is the one the test set, or an empty one with no version, as the JPA adapter answers a date
 * nobody rostered. The register and the drivers aren't read by the tests that use it.
 */
public final class FixedFleetViews implements FleetViews {

    private final Map<DeliveryDate, RosterView> rosters = new LinkedHashMap<>();

    /**
     * Sets the roster a date answers.
     *
     * @param roster the roster
     * @return this fake
     */
    public FixedFleetViews withRoster(RosterView roster) {
        rosters.put(roster.date(), roster);
        return this;
    }

    @Override
    public RegisterView getFleetRegister() {
        throw new UnsupportedOperationException("no test of the roster query reads the register");
    }

    @Override
    public List<DriverView> listDrivers() {
        throw new UnsupportedOperationException("no test of the roster query reads the drivers");
    }

    @Override
    public RosterView getRoster(DeliveryDate date) {
        return rosters.getOrDefault(date, new RosterView(date, List.of(), List.of(), Optional.empty()));
    }
}
