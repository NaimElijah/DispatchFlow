package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only service holding its module's views names READ COMMITTED, the login's own
 * level, so a solve that commits between two of its queries still mixes two copies (ADR-178).
 */
@Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
public class ReadsAViewAtReadCommitted {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ReadsAViewAtReadCommitted(ThetaViews views) {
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
