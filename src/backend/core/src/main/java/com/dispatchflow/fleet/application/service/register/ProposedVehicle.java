package com.dispatchflow.fleet.application.service.register;

import com.dispatchflow.fleet.domain.register.Capacity;
import com.dispatchflow.fleet.domain.register.Plate;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.register.VehicleName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * A vehicle's details as the request gives them, before the domain checks them (FR-05, FR-131). The
 * controller builds this from plain values at the boundary, and {@link AddVehicle} and {@link
 * ChangeVehicle} turn it into a {@link VehicleDetails} inside their recorded attempt, so a value the
 * domain refuses leaves an audit record (ADR-149, ADR-150, ADR-160 decision 8).
 *
 * @param name the display name, as typed
 * @param plate the licence plate, as typed, with or without spaces and hyphens
 * @param capacityKg the most kilograms it carries
 * @param capacityLitres the most litres it carries
 * @param startDepot where its routes start
 * @param endDepot where its routes end, which may be the same depot
 */
public record ProposedVehicle(
        String name,
        String plate,
        BigDecimal capacityKg,
        BigDecimal capacityLitres,
        DepotId startDepot,
        DepotId endDepot) {

    /** Checks every part is present. */
    public ProposedVehicle {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(plate, "plate");
        Objects.requireNonNull(capacityKg, "capacityKg");
        Objects.requireNonNull(capacityLitres, "capacityLitres");
        Objects.requireNonNull(startDepot, "startDepot");
        Objects.requireNonNull(endDepot, "endDepot");
    }

    /**
     * Builds the domain's details from these values, checking them in the order of the fields, so
     * when several are refused, the first one's refusal is thrown.
     *
     * @return the details; whether their depots are active and their name and plate are free is the
     *     register's to check
     * @throws RuleViolation with Fleet's {@code BlankVehicleName} or {@code InvalidPlate}, or the
     *     kernel's {@code TextTooLong} or {@code TextHasForbiddenCharacters}, each naming its field
     *     (ADR-215); or with the kernel's {@code NonPositiveQuantity} or {@code QuantityOutOfRange}
     *     for a capacity (BR-50, ADR-061)
     */
    VehicleDetails toDetails() {
        return new VehicleDetails(
                RuleViolation.buildOrRefuseField("name", () -> VehicleName.of(name)),
                RuleViolation.buildOrRefuseField("plate", () -> Plate.of(plate)),
                Capacity.of(Weight.kilograms(capacityKg), Volume.litres(capacityLitres)),
                startDepot,
                endDepot);
    }
}
