package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean: a read-write service that also reads its module's views keeps the login's READ COMMITTED,
 * which "lock, then read" needs, and its read-only method asks for REPEATABLE READ (ADR-162,
 * ADR-178).
 */
@Transactional
public class ChangesBesideAView {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ChangesBesideAView(ThetaViews views) {
        this.views = views;
    }

    /**
     * Reads the count before a change.
     *
     * @return how many ledgers there are
     */
    public long count() {
        return views.ledgerCount();
    }

    /**
     * Reads the count for a report, in a read-only transaction of its own.
     *
     * @return how many ledgers there are
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public long countForAReport() {
        return views.ledgerCount();
    }
}
