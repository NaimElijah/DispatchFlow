package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-only service that holds no query port asks for SERIALIZABLE, which buys nothing
 * while every write runs at READ COMMITTED, and would start failing with serialization errors the
 * day a write runs at SERIALIZABLE. It may ask for REPEATABLE READ or for nothing (ADR-179).
 */
@Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
public class ReadsWithoutAViewAtSerializable {

    private final Ledgers ledgers;

    /**
     * @param ledgers where ledgers are kept
     */
    public ReadsWithoutAViewAtSerializable(Ledgers ledgers) {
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
