package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.PersonalData;
import java.util.List;
import java.util.Objects;

/**
 * An import row as the preview shows it: the row, and every error the preview found in it (FR-203).
 * A confirmation checks the rows again but never updates these errors: a refused one leaves them as
 * they are, and a successful one deletes them with the preview's rows (NFR-31).
 *
 * @param row the row as read
 * @param errors its errors, in the order found; empty for a row that passed the preview's checks
 */
public record PreviewRow(ImportRow row, List<DomainError> errors) implements PersonalData {

    /** Copies the errors. */
    public PreviewRow {
        Objects.requireNonNull(row, "row");
        errors = List.copyOf(errors);
    }

    /**
     * A form that hides the row, because it holds personal data.
     *
     * @return {@code PreviewRow[redacted]}
     */
    @Override
    public String toString() {
        return "PreviewRow[redacted]";
    }
}
