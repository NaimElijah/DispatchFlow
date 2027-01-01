package com.dispatchflow.fleet.domain.driver;

import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import jakarta.persistence.Embeddable;
import java.util.Objects;

/**
 * A driver's personal fields: their name and their contact phone, which FR-132 puts beside their
 * route in the web app. Anonymizing the driver removes both together (BR-98, ADR-075), and {@link
 * #toString()} hides them (NFR-19, ADR-106).
 *
 * <p>A driver embeds it in two columns, {@code name} and {@code phone}, both null once the driver
 * is anonymized. Each part's converter rebuilds that part through the part's {@code ofStored},
 * which throws {@code StoredStateInvalid} for a damaged value. The constructor only checks both
 * parts are present, so Hibernate's own record instantiator can build the contact (ADR-126).
 *
 * @param name the driver's name
 * @param phone the driver's contact phone, never a recovery channel (FR-200)
 */
@Embeddable
public record DriverContact(DriverName name, PhoneNumber phone) implements PersonalData {

    /** Checks both are present. */
    public DriverContact {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(phone, "phone");
    }

    /**
     * A form that hides the name and the phone, because both are personal data.
     *
     * @return {@code DriverContact[redacted]}
     */
    @Override
    public String toString() {
        return "DriverContact[redacted]";
    }
}
