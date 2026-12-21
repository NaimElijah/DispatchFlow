package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.Version;
import java.util.Objects;

/**
 * The outcome of adding a depot: the new depot's ID, and the register's version once the add was
 * stored, which the answer's {@code ETag} carries (FR-04, BR-76).
 *
 * @param depot the new depot's ID
 * @param version the register's version after the add
 */
public record AddedDepot(DepotId depot, Version version) {

    /** Checks both parts are present. */
    public AddedDepot {
        Objects.requireNonNull(depot, "depot");
        Objects.requireNonNull(version, "version");
    }
}
