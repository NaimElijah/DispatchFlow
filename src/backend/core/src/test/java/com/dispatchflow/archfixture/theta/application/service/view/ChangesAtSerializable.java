package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-write service asks for SERIALIZABLE. Its reads after a lock would see the copy from
 * before the lock, where "lock, then read" needs the login's READ COMMITTED (ADR-162, ADR-178).
 */
@Transactional(isolation = Isolation.SERIALIZABLE)
public class ChangesAtSerializable {

    private final Ledgers ledgers;

    /**
     * @param ledgers where ledgers are kept
     */
    public ChangesAtSerializable(Ledgers ledgers) {
        this.ledgers = ledgers;
    }

    /**
     * Reads the count before a change.
     *
     * @return how many ledgers there are
     */
    public long count() {
        return ledgers.count();
    }
}
