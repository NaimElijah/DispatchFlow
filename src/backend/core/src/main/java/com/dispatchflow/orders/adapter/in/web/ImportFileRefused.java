package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.orders.adapter.in.web.importfile.FileRefusal;
import java.util.Objects;

/**
 * An upload whose file the reader refused before any row reached Customers &amp; Orders (FR-209,
 * FR-309, FR-314, FR-416, NFR-287). {@link OrderImportController} throws it once the refusal's
 * audit record is stored, and {@link OrdersErrorHandler} answers it with the refusal's code and
 * params. Its message names the reason only, never a cell's text (NFR-19).
 */
final class ImportFileRefused extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient FileRefusal refusal;

    /**
     * Creates the exception.
     *
     * @param refusal why the reader refused the file
     */
    ImportFileRefused(FileRefusal refusal) {
        super(Objects.requireNonNull(refusal, "refusal").toString());
        this.refusal = refusal;
    }

    /**
     * Why the reader refused the file.
     *
     * @return the refusal
     */
    FileRefusal refusal() {
        return refusal;
    }
}
