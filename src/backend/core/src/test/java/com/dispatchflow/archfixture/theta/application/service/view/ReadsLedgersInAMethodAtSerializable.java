package com.dispatchflow.archfixture.theta.application.service.view;

import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 12: a read-write service that holds no query port opens a read-only transaction of its own,
 * on a method, at SERIALIZABLE. A method's annotation replaces the class's, so the method is checked
 * on its own (ADR-179).
 */
@Transactional
public class ReadsLedgersInAMethodAtSerializable {

    private final Ledgers ledgers;

    /**
     * @param ledgers where ledgers are kept
     */
    public ReadsLedgersInAMethodAtSerializable(Ledgers ledgers) {
        this.ledgers = ledgers;
    }

    /**
     * Reads the count in a read-only transaction of its own.
     *
     * @return how many ledgers there are
     */
    @Transactional(readOnly = true, isolation = Isolation.SERIALIZABLE)
    public long count() {
        return ledgers.count();
    }
}
