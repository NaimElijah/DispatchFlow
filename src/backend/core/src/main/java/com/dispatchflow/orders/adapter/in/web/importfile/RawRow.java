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
 * One data row of an import file as the reader read it: its number and the text of each column the
 * file holds (ADR-086). A column the file leaves out is absent here; a column present but empty
 * holds the empty string. #183 turns a {@code RawRow} into an {@code ImportRow}, parsing each cell
 * into a domain value or collecting its refusal.
 *
 * <p>It holds customers' names, phones, addresses and notes, so it is personal data and prints
 * redacted (NFR-19). No refusal quotes a cell's text.
 *
 * @param number the row's number, 1 for the first data row (the header is not a data row)
 * @param values the text of each present column
 */
public record RawRow(RowNumber number, Map<ImportColumn, String> values) implements PersonalData {

    /** Copies the values into an unmodifiable map, keyed in the columns' declared order. */
    public RawRow {
        Objects.requireNonNull(number, "number");
        Objects.requireNonNull(values, "values");
        values = values.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(values));
    }

    /**
     * The text of a column, if the file holds it.
     *
     * @param column the column to read
     * @return its text, or empty when the file leaves the column out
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
