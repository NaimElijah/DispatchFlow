package com.dispatchflow.orders.domain;

import java.util.Locale;

/**
 * A column of an order import file (FR-309, ADR-086). These are the eighteen fixed, named columns,
 * in the order ADR-086 lists them. The enum holds the canonical name only; the file reader's one
 * alias table maps every accepted header, English or Hebrew, to a column (FR-84), so the domain
 * names a column and the adapter knows its spellings.
 *
 * <p>The import's row errors name the column they refuse with a value of this enum.
 */
public enum ImportColumn {
    /** The customer's name (FR-08, FR-59). */
    CUSTOMER_NAME,
    /** The delivery address as typed (FR-08). */
    ADDRESS,
    /** The customer's contact phone (FR-59, FR-377). */
    PHONE,
    /** The delivery date (BR-116, BR-141). */
    DATE,
    /** The start of the delivery window (BR-49). */
    WINDOW_START,
    /** The end of the delivery window (BR-49). */
    WINDOW_END,
    /** The order's weight in kilograms (ADR-061). */
    WEIGHT_KG,
    /** The order's volume in litres (ADR-061). */
    VOLUME_L,
    /** The service time in minutes (BR-124). */
    SERVICE_MIN,
    /** The priority, 1 to 5 (BR-53). */
    PRIORITY,
    /** Whether the order may be left at the door (FR-364). */
    LEAVE_AT_DOOR,
    /** The order's external reference (FR-85); its uniqueness on a date is FR-211. */
    REFERENCE,
    /** A standing note for drivers (FR-08). */
    DELIVERY_NOTE,
    /** The floor, part of the access details (DL §4.3). */
    FLOOR,
    /** The apartment, part of the access details (DL §4.3). */
    APARTMENT,
    /** The entrance code, part of the access details (DL §4.3). */
    ENTRANCE_CODE,
    /** The recipient's name, when it differs from the customer's (DL §4.3). */
    RECIPIENT_NAME,
    /** The recipient's phone, when it differs from the customer's (DL §4.3). */
    RECIPIENT_PHONE;

    /**
     * The column's canonical name, as ADR-086 writes it: the constant's name in lower case, such as
     * {@code customer_name}. It names the column in a refusal and in the import template (FR-84).
     *
     * @return the canonical name
     */
    public String columnName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
