package com.dispatchflow.fleet.domain.register;

import com.dispatchflow.fleet.domain.FleetError.BlankVehicleName;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SharedKernelError.TextHasForbiddenCharacters;
import com.dispatchflow.shared.SharedKernelError.TextTooLong;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TextKind;
import java.util.Objects;

/**
 * A vehicle's display name, which identifies it on the map, the timeline, the phone app and
 * printouts (FR-131, FR-198). BR-48 keeps it unique among active vehicles.
 *
 * <p>It is read through the kernel's text rule as a {@link TextKind#NAME} (ADR-106): Unicode NFC,
 * trimmed at both ends of whatever renders as nothing (spaces, format characters and the like), at
 * most 100 code points, and with no character that {@link PlainText} refuses, such as a control
 * character or a bidi embedding, override or isolate control. The name keeps that text for display.
 * BR-48 compares two names in a matching form that also drops variation selectors and format
 * characters, folds the apostrophe, quote and dash variants to one geresh, gershayim and hyphen,
 * and makes every run of whitespace one space, so a name that differs only in these is the
 * same name; the comparison is case-sensitive (ADR-111).
 *
 * @param value the normalized name
 */
public record VehicleName(String value) {

    /**
     * Normalizes and checks the name.
     *
     * @throws RuleViolation with {@link BlankVehicleName} when nothing is left after normalizing, or with
     *     the kernel's {@link TextTooLong} or {@link TextHasForbiddenCharacters}
     */
    public VehicleName {
        PlainText text = PlainText.of(TextKind.NAME, Objects.requireNonNull(value, "value"));
        if (text.isEmpty()) {
            throw new RuleViolation(new BlankVehicleName());
        }
        value = text.text();
    }

    /**
     * Reads a name as a user typed it.
     *
     * @param text the name as typed
     * @return the normalized name
     * @throws RuleViolation with {@link BlankVehicleName} when nothing is left after normalizing, or with
     *     the kernel's {@link TextTooLong} or {@link TextHasForbiddenCharacters}
     */
    public static VehicleName of(String text) {
        return new VehicleName(text);
    }

    /**
     * Rebuilds a stored name through the same rule, so a name the rule refuses is damaged state,
     * never a user's mistake.
     *
     * @param stored the name as stored
     * @return the name
     * @throws StoredStateInvalid when the rule refuses the stored name, or it is blank
     */
    public static VehicleName ofStored(String stored) {
        return StoredStateInvalid.restoreOrThrow(VehicleName.class, () -> new VehicleName(stored));
    }
}
