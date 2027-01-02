package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.port.out.ImportPreviewView;
import com.dispatchflow.orders.application.port.out.ImportTemplateView;
import com.dispatchflow.orders.application.port.out.ImportView;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The order import screens' reads (FR-84, FR-203, FR-414, ADR-086): a preview to check before
 * confirming, an import read again by its state, and the template file's columns. Every read is the
 * dispatcher's, authorized by role from its operation (ADR-068); no driver scope applies.
 *
 * <p>It is wired as a bean because {@code getPreview} and {@code getPreviewOrRejectedRows} are
 * built and called; {@code getTemplateColumns} still throws (ADR-203).
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ImportQueries {

    private static final String IMPORT_KIND = ImportBatch.class.getSimpleName();

    private final OrdersViews views;
    private final Clock clock;

    /**
     * Creates the queries.
     *
     * @param views Customers &amp; Orders' read port
     * @param clock the time a preview's hour is measured against
     */
    public ImportQueries(OrdersViews views, Clock clock) {
        this.views = views;
        this.clock = clock;
    }

    /**
     * A preview with every row and every error, and how many rows the preview's check rejected
     * (FR-203, FR-204), its encoding (FR-313) and when it expires (FR-399). Confirming checks every
     * row again (ADR-172 decision 2).
     *
     * <p>A row matching several customers comes with each of them by name and address (FR-312).
     *
     * @param actor the dispatcher
     * @param batch the import
     * @return the preview
     * @throws NotFound when no import has the ID, or it is no longer previewed, or its hour has
     *     passed
     */
    public ImportPreviewView getPreview(Actor actor, ImportBatchId batch) {
        return findOpenPreview(batch).orElseThrow(() -> new NotFound(IMPORT_KIND, batch.value()));
    }

    /**
     * An import read again, by its state (FR-203, FR-414): a preview with every row, as {@link
     * #getPreview} reads it, or a confirmed import with each row it left out, by its number with
     * every reason and never a row's contents (NFR-31). Both reads see one copy of the data
     * (ADR-178 decision 5).
     *
     * @param actor the dispatcher
     * @param batch the import
     * @return the preview, or the confirmed import's rejected rows
     * @throws NotFound when no import has the ID, or it was discarded or expired, or it is a
     *     preview whose hour has passed, so there is nothing to show (FR-399)
     */
    public ImportView getPreviewOrRejectedRows(Actor actor, ImportBatchId batch) {
        return findOpenPreview(batch)
                .<ImportView>map(preview -> preview)
                .or(() -> views.findRejectedRows(batch))
                .orElseThrow(() -> new NotFound(IMPORT_KIND, batch.value()));
    }

    /**
     * A preview whose hour has not passed. The hourly sweep, {@code ExpireImportPreviews}, stores a
     * preview as expired only at a run after the preview's hour ends, so the read measures
     * the hour itself, as confirming does (FR-399).
     */
    private Optional<ImportPreviewView> findOpenPreview(ImportBatchId batch) {
        return views.findImportPreview(batch).filter(preview -> clock.now().isBefore(preview.expiresAt()));
    }

    /**
     * The order import's template: its fixed, named columns (FR-84, FR-309).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @return the template's columns
     */
    public ImportTemplateView getTemplateColumns(Actor actor) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
