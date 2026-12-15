package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only service that holds no query port names READ UNCOMMITTED, which PostgreSQL runs
 * as the login's READ COMMITTED at the cost of three round trips. It may ask for REPEATABLE READ or
 * for nothing (ADR-179).
 */
@Transactional(readOnly = true, isolation = Isolation.READ_UNCOMMITTED)
public class ReadsWithoutAViewAtReadUncommitted {

    private final Ledgers ledgers;

    /**
     * @param ledgers where ledgers are kept
     */
    public ReadsWithoutAViewAtReadUncommitted(Ledgers ledgers) {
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
