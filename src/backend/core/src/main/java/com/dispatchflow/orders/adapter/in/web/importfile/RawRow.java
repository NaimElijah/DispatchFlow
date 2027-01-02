package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.shared.PersonalData;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * One data row of an import file as the reader read it: its number, the text of each column the
 * header names, and how its cells line up with the header (ADR-086). {@code ImportRowParser} turns a
 * {@code RawRow} into an {@code ImportRow}, parsing each cell into a domain value or collecting its
 * refusal.
 *
 * <p>Its {@link #number} is the row a spreadsheet shows, counting the header as row 1, so the first
 * data row is 2; empty rows are counted too, so each row keeps its number (FR-412, FR-415). A cell
 * present and blank holds its text as the file has it, empty or only spaces; a column past the
 * row's cells is absent from {@link #values}.
 *
 * <p>{@link #cellCount} is the row's cell count, not counting the blank cells a spreadsheet pads
 * past the header, and {@link #headerWidth} is the header's. {@link #widthMatchesHeader()} is
 * {@code false} when they differ — the row has fewer cells than the header, or a filled cell past
 * it — and {@code ImportRowParser} then rejects the row by its number with a {@code
 * RowWidthMismatch(cellCount, headerWidth)} rather than read a shifted or padded cell as a value
 * (FR-203, ADR-172 decision 11). The reader never pads a short row or drops a filled cell silently.
 *
 * <p>It holds customers' names, phones, addresses and notes, so it is personal data and prints
 * redacted (NFR-19). No refusal quotes a cell's text.
 *
 * @param number the row's number, as a spreadsheet shows it (FR-412)
 * @param values the text of each column the header names and the row holds, by column
 * @param cellCount the row's cell count, trailing blanks past the header not counted
 * @param headerWidth the header's cell count, trailing blanks not counted
 */
public record RawRow(RowNumber number, Map<ImportColumn, String> values, int cellCount, int headerWidth)
        implements PersonalData {

    /** Copies the values into an unmodifiable map, keyed in the columns' declared order. */
    public RawRow {
        Objects.requireNonNull(number, "number");
        Objects.requireNonNull(values, "values");
        values = values.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(values));
    }

    /**
     * Whether the row's cells line up with the header's columns.
     *
     * @return {@code true} when the counts match, so {@code ImportRowParser} reads the row; {@code
     *     false} when they don't, so it rejects the row by its number
     */
    public boolean widthMatchesHeader() {
        return cellCount == headerWidth;
    }

    /**
     * The text of a column, if the row holds it.
     *
     * @param column the column to read
     * @return its text, or empty when the header leaves the column out or the row is too short to
     *     reach it
     */
    public Optional<String> value(ImportColumn column) {
        return Optional.ofNullable(values.get(column));
    }

    /**
     * A form that hides the row, because it holds personal data.
     *
     * @return {@code RawRow[redacted]}
     */
    @Override
    public String toString() {
        return "RawRow[redacted]";
    }
}
