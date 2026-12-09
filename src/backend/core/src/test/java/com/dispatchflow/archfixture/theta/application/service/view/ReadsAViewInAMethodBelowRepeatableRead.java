package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only method of a service holding its module's views opens its own transaction at
 * the login's READ COMMITTED. A method's annotation replaces the class's, so the class alone does not
 * settle the level (ADR-178).
 */
@Transactional
public class ReadsAViewInAMethodBelowRepeatableRead {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ReadsAViewInAMethodBelowRepeatableRead(ThetaViews views) {
        this.views = views;
    }

    /**
     * Reads the count in a read-only transaction of its own.
     *
     * @return how many ledgers there are
     */
    @Transactional(readOnly = true)
    public long count() {
        return views.ledgerCount();
    }
}
