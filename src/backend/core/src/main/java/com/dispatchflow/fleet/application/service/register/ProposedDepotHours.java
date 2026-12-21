package com.dispatchflow.fleet.application.service.register;

import java.time.LocalTime;
import java.util.Objects;

/**
 * A depot's opening hours as the request gives them, before the domain checks them: one opening and
 * one closing wall-clock time in Israel (FR-129, ADR-103). The controller builds this plain pair at
 * the boundary and the use case turns it into a {@link
 * com.dispatchflow.fleet.domain.register.DepotHours} inside its recorded attempt, so hours the
 * domain refuses leave an audit record (ADR-149, ADR-150, ADR-160 decision 8).
 *
 * @param opens when routes may first leave the depot
 * @param closes when routes must be back
 */
public record ProposedDepotHours(LocalTime opens, LocalTime closes) {

    /** Checks both ends are present. */
    public ProposedDepotHours {
        Objects.requireNonNull(opens, "opens");
        Objects.requireNonNull(closes, "closes");
    }
}
