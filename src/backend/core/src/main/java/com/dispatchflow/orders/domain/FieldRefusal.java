package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.DomainError;

/**
 * Names each refusal a single import field can raise when the reader builds its value (FR-203,
 * ADR-086). It is the reason of an {@link OrdersError.FieldRefused}, which keeps this name in place
 * of the value's own error. So the preview and the response say which rule a cell broke without
 * that error's type or details.
 *
 * <p>Each constant's name is the {@code code} of the refusal it stands for, so {@link #of} finds
 * the constant by that code. A stored field refusal holds the constant's name, and reads back as
 * the same constant (ADR-127 decision 7).
 */
public enum FieldRefusal {
    /** The address held no letter or digit, such as {@code -} (FR-08, FR-310). */
    BLANK_ADDRESS,
    /** A name held nothing visible, such as only a no-break space (FR-59, FR-87). */
    BLANK_CONTACT_NAME,
    /** The phone was not a valid number (FR-377). */
    INVALID_PHONE_NUMBER,
    /** The text was longer than its kind allows (ADR-106). */
    TEXT_TOO_LONG,
    /** The text held a character its kind forbids (ADR-106). */
    TEXT_HAS_FORBIDDEN_CHARACTERS,
    /** The date fell outside the years a delivery date may take. */
    DATE_OUT_OF_RANGE,
    /** The window's start was not before its end (BR-35). */
    INVALID_TIME_WINDOW,
    /** A window time fell in an hour the clock skips for daylight saving (ADR-088). */
    NONEXISTENT_LOCAL_TIME,
    /** The weight or volume was zero or negative (BR-50). */
    NON_POSITIVE_QUANTITY,
    /** The weight or volume had more digits than allowed (ADR-061). */
    QUANTITY_OUT_OF_RANGE,
    /** The priority was outside 1 to 5 (BR-53). */
    PRIORITY_OUT_OF_RANGE,
    /** The service time was zero or negative (BR-35). */
    NON_POSITIVE_SERVICE_TIME,
    /** The service time was longer than a day (BR-140). */
    SERVICE_TIME_TOO_LONG;

    /**
     * The field refusal a value's refusal stands for, matched by its code.
     *
     * @param error the refusal a field's value raised, such as the kernel's {@code QuantityOutOfRange}
     * @return the matching field refusal
     * @throws AssertionError when no field refusal has the error's code: a field raised a refusal the
     *     import does not model, which is a programming error in the reader, never a user's mistake
     */
    public static FieldRefusal of(DomainError error) {
        for (FieldRefusal refusal : values()) {
            if (refusal.name().equals(error.code())) {
                return refusal;
            }
        }
        throw new AssertionError("an import field raised a refusal the import does not model: " + error.code());
    }
}
