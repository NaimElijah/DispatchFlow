package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.StoredStateInvalid;
import java.util.List;
import java.util.Objects;

/**
 * One row of an import file as {@code ImportRowParser} parsed it (ADR-086). It is either {@link
 * Parsed}, with every field read, or {@link Unreadable}: with the refusal of each field the parser
 * could not read and the cells' text to show, or, when the row's cells don't line up with the
 * header, with that one refusal and no text (ADR-172). The parser is in the order import's web
 * adapter; the domain receives its rows and never reads bytes.
 */
public sealed interface ImportRow extends PersonalData {

    /**
     * The row's number in the file, as a spreadsheet shows it.
     *
     * @return the number, 2 or more: the header is row 1 (FR-412)
     */
    RowNumber number();

    /**
     * A row whose fields were all read.
     *
     * @param number the row's number
     * @param line its fields
     */
    record Parsed(RowNumber number, ImportLine line) implements ImportRow {

        /** Checks both parts are given. */
        public Parsed {
            Objects.requireNonNull(number, "number");
            Objects.requireNonNull(line, "line");
        }

        /**
         * A form that hides the row, because it holds personal data.
         *
         * @return {@code ImportRow.Parsed[redacted]}
         */
        @Override
        public String toString() {
            return "ImportRow.Parsed[redacted]";
        }
    }

    /**
     * A row the reader could not read whole. Either it refused one or more fields, such as a weight
     * with more than two decimals, which the kernel's {@code Weight} refuses with {@code
     * QuantityOutOfRange} (ADR-102), or the row's cells don't line up with the header, so it read
     * none of them (ADR-172 decision 11).
     *
     * @param number the row's number
     * @param fieldErrors why it can't be read: each field's refusal, in column order, or the one
     *     {@code RowWidthMismatch}; never empty
     * @param cellTexts the text of its filled cells, only to be shown (FR-420); none when the cells
     *     don't line up with the header
     */
    record Unreadable(RowNumber number, List<DomainError> fieldErrors, CellTexts cellTexts) implements ImportRow {

        /**
         * A row with no text to show, because its cells may have shifted from their columns.
         *
         * @param number the row's number
         * @param fieldErrors why it can't be read; never empty
         */
        public Unreadable(RowNumber number, List<DomainError> fieldErrors) {
            this(number, fieldErrors, CellTexts.NONE);
        }

        /**
         * Copies the refusals.
         *
         * @throws StoredStateInvalid when there are none: a row with no refusal was read, so an empty
         *     list is a reader bug or a damaged stored row, never a user's mistake
         */
        public Unreadable {
            Objects.requireNonNull(number, "number");
            Objects.requireNonNull(cellTexts, "cellTexts");
            fieldErrors = List.copyOf(fieldErrors);
            if (fieldErrors.isEmpty()) {
                throw new StoredStateInvalid(ImportRow.class, "an unreadable row names no refused field");
            }
        }

        /**
         * A form that hides the row, because it holds personal data.
         *
         * @return {@code ImportRow.Unreadable[redacted]}
         */
        @Override
        public String toString() {
            return "ImportRow.Unreadable[redacted]";
        }
    }
}
