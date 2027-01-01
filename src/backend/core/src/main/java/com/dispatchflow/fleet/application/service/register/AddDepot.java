package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;

/**
 * A dispatcher adds a depot (FR-04). It may have no location yet, and then starts and ends no route
 * (FR-197). It may have opening hours, which routes keep to (FR-129, BR-46). Here a location is a
 * point on the map; once setting a depot's location by address is built, an address can give it too
 * (FR-130). Before the register has ever been stored the add creates it from {@code
 * FleetRegister.empty()}.
 *
 * <p>{@link AddDepotChange} holds the transaction, which adds the depot, stores the register and
 * writes the audit record of its success (ADR-129). A refused add rolls the change back, and the
 * use case then records the refusal in a transaction of its own, through {@link Refusals} (NFR-23,
 * ADR-110, ADR-149, ADR-150). The record names no depot, since none was made.
 * A stale version's refusal is instead recorded by the call wrapper, which names no depot either.
 *
 * <p>The name and the hours go in as plain values and become a {@link DepotName} and a {@link
 * DepotHours} inside the recorded attempt, so a name or hours the domain refuses leaves an audit
 * record; a location is a {@link GeoPoint}, whose coordinates the contract fully checks, so the
 * controller builds it (ADR-160).
 */
public final class AddDepot {

    private final AddDepotChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the add's transaction
     * @param auditLog the audit trail, which a refused add is recorded in
     * @param clock the time a refused add is recorded at
     */
    public AddDepot(AddDepotChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Adds the depot.
     *
     * <p>It builds the depot's name, and its hours when given, inside the recorded attempt. So the
     * refusal of a blank or over-long name, or of hours whose closing time is not after the opening
     * time, is recorded like any other (ADR-160 decision 8).
     *
     * @param actor the dispatcher
     * @param name the depot's name, as the request gave it
     * @param location its location, if a point was placed (FR-130, FR-197)
     * @param hours its opening hours, as the request gave them, if it has any (FR-129)
     * @param expected the register's version the caller last read, or empty before the register is
     *     first stored, which sends {@code If-None-Match: *} (BR-76)
     * @return the new depot's ID, with the register's version its add stored, for the answer's
     *     {@code ETag}
     * @throws RuleViolation with Fleet's {@code BlankDepotName} or {@code InvalidDepotHours}, or the
     *     kernel's {@code TextTooLong} or {@code TextHasForbiddenCharacters}, once its refused record
     *     is stored; the name's refusals name their field (ADR-215)
     * @throws StaleVersion when the register is not at {@code expected}, or changed before the save
     *     (BR-76)
     */
    public AddedDepot add(
            Actor actor,
            String name,
            Optional<GeoPoint> location,
            Optional<ProposedDepotHours> hours,
            Optional<Version> expected) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(),
                () -> change.apply(
                        actor,
                        RuleViolation.buildOrRefuseField("name", () -> DepotName.of(name)),
                        location,
                        hours.map(proposed -> DepotHours.of(proposed.opens(), proposed.closes())),
                        expected));
    }
}
