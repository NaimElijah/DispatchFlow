package com.dispatchflow.web;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The one form in which a request writes each type that the libraries reading it take in several
 * (ADR-212). {@link ServedJson} reads a body's values through it and {@link ServedParameters} those of
 * a path, a query and a header, so the two can't come to accept different forms.
 */
final class ContractForms {

    private ContractForms() {}

    /**
     * Reads the contract's {@code format: date}.
     *
     * @param text the date as {@code YYYY-MM-DD}, or in ISO 8601's signed form for a year outside 0 to
     *     9999, which is read so that the domain refuses it with {@code DATE_OUT_OF_RANGE}
     * @return the date
     * @throws IllegalArgumentException when the text is in any other form, or names no real day
     */
    static LocalDate date(String text) {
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
     * Reads the contract's {@code format: uuid}.
     *
     * @param text the ID's 36 characters, its hexadecimal digits in either case (RFC 9562)
     * @return the ID
     * @throws IllegalArgumentException when the text is in any other form
     */
    static UUID id(String text) {
        UUID id = UUID.fromString(text);
        // fromString also reads shorter groups, so 1-1-1-1-1 would name an ID the text doesn't write.
        if (!id.toString().equalsIgnoreCase(text)) {
            throw new IllegalArgumentException("not the 36-character form of an ID");
        }
        return id;
    }

    /**
     * Reads the contract's {@code type: integer} from a parameter's text.
     *
     * @param text the number's digits, after a {@code -} if negative, with no leading zero and never
     *     {@code -0}
     * @return the number
     * @throws IllegalArgumentException when the text is in any other form, or the number doesn't fit
     */
    static Integer wholeNumber(String text) {
        int number = Integer.parseInt(text);
        // parseInt also reads a plus sign, leading zeros and the digits of other scripts.
        if (!String.valueOf(number).equals(text)) {
            throw new IllegalArgumentException("not a whole number as JSON writes it");
        }
        return number;
    }
}
