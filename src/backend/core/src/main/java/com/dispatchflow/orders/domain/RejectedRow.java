package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.StoredStateInvalid;
import java.util.Objects;

/**
 * A row a confirmed import left out, as the batch keeps it for the dispatcher to read again: its
 * number and every reason it was rejected, without the row's contents (FR-204, FR-414, FR-417). It
 * holds no personal value, because no error holds text (ADR-106): only codes, numbers, dates, times
 * and matching customers' IDs (FR-417). An {@link OrdersError.AmbiguousAddress} holds customer IDs,
 * and a customer ID stops pointing to anyone once the customer is anonymized (NFR-260).
 *
 * @param rowNumber the row's number in the file (FR-412)
 * @param errors every reason the row was rejected, in the order found; never empty
 */
public record RejectedRow(RowNumber rowNumber, RowErrors errors) {

    /**
     * Checks the row has a reason.
     *
     * @throws StoredStateInvalid when the errors are empty: only a row with an error is rejected, so
     *     this is a bug or a damaged stored row, never a user's mistake
     */
    public RejectedRow {
        Objects.requireNonNull(rowNumber, "rowNumber");
        Objects.requireNonNull(errors, "errors");
        if (errors.errors().isEmpty()) {
            throw new StoredStateInvalid(RejectedRow.class, "a rejected row has a reason");
        }
    }
}
