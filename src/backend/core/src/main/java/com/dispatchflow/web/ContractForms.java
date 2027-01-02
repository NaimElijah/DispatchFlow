package com.dispatchflow.web;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Reads a request's dates, IDs and whole numbers in one form each, the contract's, where the
 * libraries that read them would take several (ADR-212). {@link ServedJson} reads a body's dates
 * and IDs through it, and {@link ServedParameters} the dates, IDs and whole numbers of a path, a
 * query and a header, so the two can't come to accept different forms of a date or an ID.
 */
final class ContractForms {

    /** A whole number as JSON writes it: an optional minus, then 0 or digits with no leading zero. */
    private static final Pattern WHOLE_NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)");

    private ContractForms() {}

    /**
     * Reads the contract's {@code format: date}.
     *
     * @param text the date as {@code YYYY-MM-DD}, or in ISO 8601's signed form for a year outside 0 to
     *     9999, which is read so that the domain refuses it with {@code DATE_OUT_OF_RANGE}
     * @return the date
     * @throws IllegalArgumentException when the text is in any other form, or names no real day
     */
    static LocalDate parseDate(String text) {
        LocalDate date;
        try {
            date = LocalDate.parse(text);
        } catch (DateTimeException notADate) {
            throw new IllegalArgumentException("not a date as the contract writes it", notADate);
        }
        // parse also reads a sign and padding on a year that needs neither, as in +02035-05-07.
        if (!date.toString().equals(text)) {
            throw new IllegalArgumentException("not a date as the contract writes it");
        }
        return date;
    }

    /**
     * Reads the contract's {@code type: integer} in a path, a query or a header. Spring's own reader
     * also takes {@code +5}, {@code 0x5}, {@code #5}, {@code 05} and spaces around the digits.
     *
     * @param text the number as JSON writes it, such as {@code 50} or {@code -1}
     * @return the number; the contract's range is checked after, by the generated validation
     * @throws IllegalArgumentException when the text is in any other form, or the number is outside
     *     {@code int}'s range
     */
    static Integer parseWholeNumber(String text) {
        if (!WHOLE_NUMBER.matcher(text).matches()) {
            throw new IllegalArgumentException("not a whole number as the contract writes it");
        }
        // A NumberFormatException, an IllegalArgumentException, past int's range.
        return Integer.valueOf(text);
    }

    /**
     * Reads the contract's {@code format: uuid}.
     *
     * @param text the ID's 36 characters, its hexadecimal digits in either case (RFC 9562)
     * @return the ID
     * @throws IllegalArgumentException when the text is in any other form
     */
    static UUID parseId(String text) {
        UUID id = UUID.fromString(text);
        // fromString also reads shorter groups, so 1-1-1-1-1 would name an ID the text doesn't write.
        if (!id.toString().equalsIgnoreCase(text)) {
            throw new IllegalArgumentException("not the 36-character form of an ID");
        }
        return id;
    }
}
