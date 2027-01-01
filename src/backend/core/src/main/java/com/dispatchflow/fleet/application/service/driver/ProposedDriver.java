package com.dispatchflow.fleet.application.service.driver;

import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import java.time.LocalTime;
import java.util.Objects;

/**
 * A driver's details as the request gives them, before the domain checks them (FR-06, FR-132,
 * FR-189). The controller builds this from plain values at the boundary, and {@link RegisterDriver}
 * and {@link ChangeDriverDetails} turn it into the domain's values inside their recorded attempt, so
 * a value the domain refuses leaves an audit record (ADR-149, ADR-150, ADR-160 decision 8). It holds
 * the driver's name and phone, so it prints redacted (NFR-19).
 *
 * @param name the driver's name, as typed
 * @param phone their contact phone, as typed (FR-377)
 * @param shiftStart when their default shift starts, a wall-clock time in Israel
 * @param shiftEnd when it ends
 * @param defaultVehicle the vehicle a date gets by default; registering and changing a driver don't
 *     check that it is active, and a fill skips a driver whose default vehicle is not
 */
public record ProposedDriver(
        String name, String phone, LocalTime shiftStart, LocalTime shiftEnd, VehicleId defaultVehicle)
        implements PersonalData {

    /** Checks every part is present. */
    public ProposedDriver {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(phone, "phone");
        Objects.requireNonNull(shiftStart, "shiftStart");
        Objects.requireNonNull(shiftEnd, "shiftEnd");
        Objects.requireNonNull(defaultVehicle, "defaultVehicle");
    }

    /**
     * Builds the domain's contact from the name and the phone. The name is checked first, so when
     * both are refused, the name's refusal is thrown.
     *
     * @return the name and the phone, in E.164 form
     * @throws RuleViolation with Fleet's {@code BlankDriverName}, or the kernel's {@code
     *     TextTooLong}, {@code TextHasForbiddenCharacters} or {@code InvalidPhoneNumber}, each naming
     *     its field (ADR-215)
     */
    DriverContact toContact() {
        return new DriverContact(
                RuleViolation.buildOrRefuseField("name", () -> DriverName.of(name)),
                RuleViolation.buildOrRefuseField("phone", () -> PhoneNumber.parse(phone)));
    }

    /**
     * Builds the domain's default shift.
     *
     * @return the shift hours a date gets by default
     * @throws RuleViolation with Fleet's {@code InvalidShift} when the end is not after the start
     *     (FR-190)
     */
    ShiftHours toDefaultShift() {
        return ShiftHours.of(shiftStart, shiftEnd);
    }

    /**
     * A form that hides the name and the phone.
     *
     * @return {@code ProposedDriver[redacted]}
     */
    @Override
    public String toString() {
        return "ProposedDriver[redacted]";
    }
}
