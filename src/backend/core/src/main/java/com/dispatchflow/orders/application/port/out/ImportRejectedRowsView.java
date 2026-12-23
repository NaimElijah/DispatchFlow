package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.RejectedRow;
import com.dispatchflow.shared.ImportBatchId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A confirmed import read again: each row it left out, by its number with every reason, and never a
 * row's contents (FR-204, FR-414, NFR-31). It holds no personal value, because no error holds text
 * (ADR-106).
 *
 * @param batch the import
 * @param confirmedAt when it was confirmed
 * @param rejected each rejected row's number and reasons, in row order; empty when every row
 *     imported
 */
public record ImportRejectedRowsView(ImportBatchId batch, Instant confirmedAt, List<RejectedRow> rejected)
        implements ImportView {

    /** Checks every part is present, and copies the rows. */
    public ImportRejectedRowsView {
        Objects.requireNonNull(batch, "batch");
        Objects.requireNonNull(confirmedAt, "confirmedAt");
        rejected = List.copyOf(rejected);
    }
}
