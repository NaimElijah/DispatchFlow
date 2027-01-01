package com.dispatchflow.fleet.application.api;

import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.VehicleId;
import java.time.Instant;
import java.util.Optional;

/** {@link FleetFacts} that answers a fixed register and roster, for any date asked. */
public final class FixedFleetFacts implements FleetFacts {

    private final RegisterFacts register;
    private final RosterFacts roster;

    /**
     * Creates the facts.
     *
     * @param register the register it answers
     * @param roster the roster it answers for any date
     */
    public FixedFleetFacts(RegisterFacts register, RosterFacts roster) {
        this.register = register;
        this.roster = roster;
    }

    @Override
    public RegisterFacts getFleetRegister() {
        return register;
    }

    @Override
    public RosterFacts getRosterOn(DeliveryDate date) {
        return roster;
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<RosteredDriver> findRosteredDriver(DeliveryDate date, AccountId driver) {
        throw new UnsupportedOperationException("no test reads one driver's roster yet");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public AssignabilityFact checkAssignable(DeliveryDate date, VehicleId vehicle, AccountId driver) {
        throw new UnsupportedOperationException("no test checks an assignment yet");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public FleetChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("no test reads the fleet's changes yet");
    }
}
