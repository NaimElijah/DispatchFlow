package com.dispatchflow.archfixture.theta.application.service.view;

/** A type named like a query port that is no outgoing port, so rule 12 leaves its holders alone. */
public interface LedgerViews {

    /**
     * Counts the ledgers.
     *
     * @return how many there are
     */
    long count();
}
