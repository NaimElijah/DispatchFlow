package com.dispatchflow.orders.application.port.out;

import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.PreviewRow;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * An import preview as the dispatcher checks it before confirming (FR-203, FR-204, FR-313, FR-399,
 * ADR-086): every row with every error found, how many rows the preview's check rejected, the
 * encoding the file was read in, and when the preview expires. Confirming checks every row again
 * (ADR-172 decision 2), so the count is no promise of what the confirmation leaves out. The rows
 * are personal data, so it prints redacted.
 *
 * <p>An {@code AmbiguousAddress} error holds its customers' IDs only, since an error never holds
 * text, so the view also holds each of those customers' names and addresses, read with the preview,
 * for the screen to tell them apart (FR-312). A customer anonymized since the preview is left out.
 *
 * @param batch the import
 * @param encoding how the file was decoded; Windows-1255 needs the dispatcher's confirmation
 *     (FR-313)
 * @param expiresAt when the preview stops being confirmable, an hour after it was made (FR-399)
 * @param rejectedRowCount how many rows the preview's check rejected, each with at least one error,
 *     0 or more; confirming checks every row again (FR-204, ADR-172 decision 2)
 * @param rows every row in row order, each with its errors (FR-203)
 * @param version the version the import was read at, for {@code If-Match} (BR-76)
 * @param matches every customer an {@code AmbiguousAddress} error of the rows names and that is not
 *     anonymized, each once, ordered by ID (FR-312)
 */
public record ImportPreviewView(
        ImportBatchId batch,
        FileEncoding encoding,
        Instant expiresAt,
        int rejectedRowCount,
        List<PreviewRow> rows,
        Version version,
        List<CustomerSummary> matches)
        implements ImportView, PersonalData {

    /** Checks every part is present, and copies the rows and the matches. */
    public ImportPreviewView {
        Objects.requireNonNull(batch, "batch");
        Objects.requireNonNull(encoding, "encoding");
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(version, "version");
        rows = List.copyOf(rows);
        matches = List.copyOf(matches);
    }

    /**
     * A form that hides the rows.
     *
     * @return {@code ImportPreviewView[redacted]}
     */
    @Override
    public String toString() {
        return "ImportPreviewView[redacted]";
    }
}
