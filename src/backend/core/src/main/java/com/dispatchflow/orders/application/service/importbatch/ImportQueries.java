package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.orders.application.port.out.ImportPreviewView;
import com.dispatchflow.orders.application.port.out.ImportTemplateView;
import com.dispatchflow.orders.application.port.out.OrdersViews;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.application.NotFound;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The order import screens' reads (FR-84, FR-203, ADR-086): a preview to check before confirming,
 * and the template file. Every read is the dispatcher's, authorized by role from its operation
 * (ADR-068); no driver scope applies.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ImportQueries {

    private final OrdersViews views;

    /**
     * Creates the queries.
     *
     * @param views Customers &amp; Orders' read port
     */
    public ImportQueries(OrdersViews views) {
        this.views = views;
    }

    /**
     * A preview with every row and every error, and how many rows the preview's check rejected
     * (FR-203, FR-204), its encoding (FR-313) and when it expires (FR-399). Confirming checks every
     * row again (ADR-172 decision 2).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param batch the import
     * @return the preview
     * @throws NotFound when no import has the ID, or it is no longer previewed
     */
    public ImportPreviewView preview(Actor actor, ImportBatchId batch) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * The order import's template: its fixed, named columns (FR-84, FR-309).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @return the template's columns
     */
    public ImportTemplateView template(Actor actor) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
