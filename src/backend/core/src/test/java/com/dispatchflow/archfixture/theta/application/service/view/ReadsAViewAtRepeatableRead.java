package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Clean: a read-only service holding its module's views reads them at REPEATABLE READ (ADR-178). */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReadsAViewAtRepeatableRead {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ReadsAViewAtRepeatableRead(ThetaViews views) {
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
