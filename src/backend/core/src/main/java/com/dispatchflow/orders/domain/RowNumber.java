package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.StoredStateInvalid;

/**
 * A row's number in an import file as a spreadsheet shows it: the header is row 1, so a data row is
 * 2 or more (FR-412, ADR-172). Every import file has a header row (FR-309), so a number below 2 is a
 * reader bug or a damaged stored row, never a user's mistake. The dispatcher sees it in the preview,
 * in each row's refusal and in each rejected row (FR-203, FR-204).
 *
 * @param value the row's number, 2 or more
 */
public record RowNumber(int value) implements Comparable<RowNumber> {

    private static final int FIRST_DATA_ROW = 2;

    /**
     * Checks the number.
     *
     * @throws StoredStateInvalid when the number is below 2, which no data row has
     */
    public RowNumber {
        if (value < FIRST_DATA_ROW) {
            throw new StoredStateInvalid(RowNumber.class, "a data row's number is 2 or more");
        }
    }

    /**
     * Creates the number.
     *
     * @param value the row's number, 2 or more
     * @return the number
     * @throws StoredStateInvalid when the number is below 2, which no data row has
     */
    public static RowNumber of(int value) {
        return new RowNumber(value);
    }

    @Override
    public int compareTo(RowNumber other) {
        return Integer.compare(value, other.value);
    }
}
