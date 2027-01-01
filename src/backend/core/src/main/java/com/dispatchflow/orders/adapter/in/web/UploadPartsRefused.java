package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import java.util.Objects;

/**
 * An upload that holds something besides the one {@code file} the contract declares, such as a
 * second file or a text field.
 * {@link OrderImportController} throws it once the refusal's audit record is stored, and {@link
 * OrdersErrorHandler} answers it 400 {@code INVALID_REQUEST} with its item. Its message names the
 * item's code only, never the part's name, which the caller chose.
 */
final class UploadPartsRefused extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient ProblemItem item;

    /**
     * Creates the exception.
     *
     * @param item the part beyond the one file, at its name's pointer
     */
    UploadPartsRefused(ProblemItem item) {
        super(Objects.requireNonNull(item, "item").code());
        this.item = item;
    }

    /**
     * The part beyond the one file.
     *
     * @return the item
     */
    ProblemItem extraPart() {
        return item;
    }
}
