package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean: a read-only service that holds a port but no query port asks for REPEATABLE READ, as a use
 * case whose reads must agree would. It takes no lock, so ADR-179 lets it.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ReadsWithoutAViewAtRepeatableRead {

    private final Ledgers ledgers;

    /**
     * @param ledgers where ledgers are kept
     */
    public ReadsWithoutAViewAtRepeatableRead(Ledgers ledgers) {
        this.ledgers = ledgers;
    }

    /**
     * Reads the count through the repository.
     *
     * @return how many ledgers there are
     */
    public long count() {
        return ledgers.count();
    }
}
