package com.dispatchflow.seed;

import com.dispatchflow.fleet.application.api.AssignabilityFact;
import com.dispatchflow.fleet.application.api.FleetChanges;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.VehicleId;
import java.time.Instant;
import java.util.Optional;

/**
 * A test-only stand-in for {@link FleetFacts} that answers the register and each date's roster from
 * a {@link SeedDay} (#113). It gives Planning a depot, vehicles and a roster to solve before Fleet
 * stores the real reads: {@code FleetFactsService}, the production bean, still throws, so
 * {@link SeedConfiguration} marks this one primary and it wins in every {@code *IT} and under {@code
 * just core-run}. #210 replaces it and deletes this file.
 *
 * <p>It serves only what the background solve of ARD §5.2 reads: {@link #register()} and {@link
 * #rosterOn}. The rest throw, naming the stand-in, because no seeded answer would be right: the seed
 * holds no driver status history, no assignability rule and no change log.
 */
class SeededFleetFacts implements FleetFacts {

    private final SeedDay day;

    /**
     * Creates the stand-in.
     *
     * @param day the seeded day it answers from
     */
    SeededFleetFacts(SeedDay day) {
        this.day = day;
    }

    @Override
    public RegisterFacts register() {
        return day.register();
    }

    @Override
    public RosterFacts rosterOn(DeliveryDate date) {
        return day.rosterOn(date);
    }

    @Override
    public Optional<RosteredDriver> driverOn(DeliveryDate date, AccountId driver) {
        throw unsupported();
    }

    @Override
    public AssignabilityFact assignability(DeliveryDate date, VehicleId vehicle, AccountId driver) {
        throw unsupported();
    }

    @Override
    public FleetChanges changesSince(DeliveryDate date, Instant since) {
        throw unsupported();
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException("The seed stand-in serves only register() and rosterOn(date).");
    }
}
