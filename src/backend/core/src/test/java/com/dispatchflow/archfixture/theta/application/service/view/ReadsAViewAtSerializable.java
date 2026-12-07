package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.ThetaViews;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only service holding its module's views asks for SERIALIZABLE, which buys nothing
 * over REPEATABLE READ while the writes run at READ COMMITTED (ADR-178, ADR-179).
 */
@Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
public class ReadsAViewAtSerializable {

    private final ThetaViews views;

    /**
     * @param views the module's query port
     */
    public ReadsAViewAtSerializable(ThetaViews views) {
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
