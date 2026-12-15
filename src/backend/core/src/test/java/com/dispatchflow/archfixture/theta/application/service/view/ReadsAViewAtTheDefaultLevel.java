package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only service holding its module's views reads them at the login's READ COMMITTED,
 * so a view's queries can see two copies of the data (ADR-178).
 */
@Transactional(readOnly = true)
public class ReadsAViewAtTheDefaultLevel {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ReadsAViewAtTheDefaultLevel(ThetaViews views) {
        this.views = views;
    }

    /**
     * Reads the count.
     *
     * @return how many ledgers there are
     */
    public long count() {
        return views.ledgerCount();
    }
}
