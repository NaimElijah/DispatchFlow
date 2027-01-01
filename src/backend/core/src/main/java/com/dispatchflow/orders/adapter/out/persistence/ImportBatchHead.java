package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.ImportBatch;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An import's own columns, as {@link ImportBatchRows#findBatchWithoutRows} reads them for a view,
 * without its rows (ADR-178 decision 4). Its state travels as its stored columns, which {@link
 * #state()} rebuilds through the domain's own {@code ofStored} (ADR-178 decision 3).
 *
 * @param encoding how the file was decoded
 * @param previewedAt when the preview was made
 * @param version the stored version
 * @param stateKind the stored state's name, such as {@code PREVIEWED}
 * @param stateSince when a confirmed, discarded or expired import reached its state; null while
 *     previewed
 */
record ImportBatchHead(
        FileEncoding encoding,
        Instant previewedAt,
        Long version,
        String stateKind,
        @Nullable Instant stateSince) {

    /**
     * The import's state, rebuilt from its stored columns.
     *
     * @return the state
     * @throws com.dispatchflow.shared.StoredStateInvalid when the columns hold no state
     */
    ImportBatch.State state() {
        return ImportBatch.State.ofStored(stateKind, stateSince);
    }
}
