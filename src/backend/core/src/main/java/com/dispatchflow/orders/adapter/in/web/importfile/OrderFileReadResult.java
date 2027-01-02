package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import java.util.List;
import java.util.Objects;

/**
 * What the reader makes of an uploaded file: either the rows it read, or the reason it was refused
 * (ADR-086). {@code OrderImportController} matches on it, passing the rows on to be previewed and
 * the refusal to the problem response.
 */
public sealed interface OrderFileReadResult {

    /**
     * The file's data rows, with how it was decoded and the hash of its bytes.
     *
     * @param rows the data rows, in file order, never empty
     * @param encoding how the bytes were decoded; always UTF-8 in the Alpha
     * @param hash the SHA-256 of the file's bytes, which the batch keeps (DL §4.3)
     */
    record Read(List<RawRow> rows, FileEncoding encoding, FileHash hash) implements OrderFileReadResult {

        /**
         * Copies the rows and checks every part is given.
         *
         * @throws IllegalArgumentException when there is no row: a file with none is refused
         *     instead
         */
        public Read {
            Objects.requireNonNull(rows, "rows");
            Objects.requireNonNull(encoding, "encoding");
            Objects.requireNonNull(hash, "hash");
            rows = List.copyOf(rows);
            if (rows.isEmpty()) {
                throw new IllegalArgumentException(
                        "a read file has at least one data row; a file with none is refused");
            }
        }
    }

    /**
     * The file was refused before any row could be used.
     *
     * @param refusal why it was refused
     */
    record Refused(FileRefusal refusal) implements OrderFileReadResult {

        /** Checks the refusal is given. */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }
}
