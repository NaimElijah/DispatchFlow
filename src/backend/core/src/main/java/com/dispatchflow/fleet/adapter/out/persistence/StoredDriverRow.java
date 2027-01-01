package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One driver's columns, selected by path for the drivers read (ADR-178 decision 4), without loading
 * the {@code Driver}. {@link #toView} turns it into the screen's {@link DriverView}. It holds the
 * driver's name and phone, so it prints redacted (NFR-19).
 *
 * @param id the account's UUID
 * @param status the stored status's name
 * @param retiredAt when they were retired, or {@code null}
 * @param anonymizedAt when they were anonymized, or {@code null}
 * @param contact their name and phone, or {@code null} once anonymized
 * @param defaultShift the shift hours a date gets by default
 * @param defaultVehicle the vehicle a date gets by default
 * @param version the record's version
 */
record StoredDriverRow(
        UUID id,
        String status,
        @Nullable Instant retiredAt,
        @Nullable Instant anonymizedAt,
        @Nullable DriverContact contact,
        ShiftHours defaultShift,
        VehicleId defaultVehicle,
        Long version)
        implements PersonalData {

    /**
     * The driver as the drivers screen shows them.
     *
     * @param weeklyShifts their weekly template, which a query of its own reads
     * @return the view
     * @throws StoredStateInvalid when the status has no known name or doesn't fit its times, the
     *     anonymization is dated before the retirement, or the name and phone are missing before
     *     anonymization or still there after it
     */
    DriverView toView(WeeklyShifts weeklyShifts) {
        DriverStatus rebuilt = DriverStatus.ofStored(status, retiredAt, anonymizedAt);
        if ((rebuilt instanceof DriverStatus.Anonymized) == (contact != null)) {
            throw new StoredStateInvalid(Driver.class, Driver.CONTACT_UNTIL_ANONYMIZED);
        }
        return new DriverView(
                AccountId.of(id),
                rebuilt,
                Optional.ofNullable(contact),
                defaultShift,
                defaultVehicle,
                weeklyShifts,
                Version.of(version));
    }

    /**
     * A form that hides the name and the phone.
     *
     * @return {@code StoredDriverRow[redacted]}
     */
    @Override
    public String toString() {
        return "StoredDriverRow[redacted]";
    }
}
