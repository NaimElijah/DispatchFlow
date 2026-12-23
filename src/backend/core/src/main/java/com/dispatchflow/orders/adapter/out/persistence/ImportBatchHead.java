package com.dispatchflow.orders.adapter.out.persistence;

import com.dispatchflow.orders.domain.FileEncoding;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An import's own columns, as {@link ImportBatchRows#head} reads them for a view, without its rows
 * (ADR-178 decision 4). Its state travels as its stored name, which the adapter compares with the
 * names it answers for.
 *
 * @param encoding how the file was decoded
 * @param previewedAt when the preview was made
 * @param version the stored version
 * @param state the stored state's name, such as {@code PREVIEWED}
 * @param stateSince when a confirmed, discarded or expired import reached its state; null while
 *     previewed
 */
record ImportBatchHead(
        FileEncoding encoding,
        Instant previewedAt,
        Long version,
        String state,
        @Nullable Instant stateSince) {

    /** The stored name of a preview's state. */
    static final String PREVIEWED = "PREVIEWED";

    /** The stored name of a confirmed import's state. */
    static final String CONFIRMED = "CONFIRMED";
}
