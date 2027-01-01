package com.dispatchflow.fleet.application.api;

import java.util.List;

/**
 * The fleet register as other modules read it (DL §2.2): every depot and every vehicle,
 * which the optimizer's inputs are built from (TS §2.1, {@code SolveRequestAssembler}).
 *
 * @param depots every depot, in the register's order. Retired ones are included, with nothing to
 *     mark them; no active vehicle uses one (BR-40)
 * @param vehicles every vehicle, active or not, in the register's order
 */
public record RegisterFacts(List<DepotFact> depots, List<VehicleFact> vehicles) {

    /** Copies the lists. */
    public RegisterFacts {
        depots = List.copyOf(depots);
        vehicles = List.copyOf(vehicles);
    }
}
