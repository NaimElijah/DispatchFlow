package com.dispatchflow.orders.application.port.out;

/**
 * An order import as the dispatcher reads it again, by its state (FR-203, FR-414): a preview with
 * every row, or a confirmed import with the rows it left out. A discarded or expired import keeps
 * nothing to show (NFR-31), so it has no view.
 */
public sealed interface ImportView permits ImportPreviewView, ImportRejectedRowsView {}
