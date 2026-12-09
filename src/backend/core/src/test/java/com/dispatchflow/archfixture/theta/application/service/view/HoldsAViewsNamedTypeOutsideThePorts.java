package com.dispatchflow.archfixture.theta.application.service.view;

import org.springframework.transaction.annotation.Transactional;

/**
 * Clean: a read-only service holding a type named like a query port, but not one of its module's
 * outgoing ports, keeps the login's level (ADR-178).
 */
@Transactional(readOnly = true)
public class HoldsAViewsNamedTypeOutsideThePorts {

    private final LedgerViews ledgers;

    /**
     * @param ledgers a type named like a query port
     */
    public HoldsAViewsNamedTypeOutsideThePorts(LedgerViews ledgers) {
        this.ledgers = ledgers;
    }

    /**
     * Reads the count.
     *
     * @return how many ledgers there are
     */
    public long count() {
        return ledgers.count();
    }
}
