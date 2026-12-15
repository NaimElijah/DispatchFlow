package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-write service asks for REPEATABLE READ, as a view's attribute copied onto a write
 * would. Its reads after a lock would see the copy from before the lock, where "lock, then read"
 * needs the login's READ COMMITTED (ADR-162, ADR-178).
 */
@Transactional(isolation = Isolation.REPEATABLE_READ)
public class ChangesAtRepeatableRead {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ChangesAtRepeatableRead(ThetaViews views) {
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
}
