package com.dispatchflow.archfixture.theta.application.service.audit;

import com.dispatchflow.archfixture.theta.application.api.AuditLog;
import com.dispatchflow.archfixture.theta.application.port.out.Ledgers;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rule 10's exception: a {@code Change} that answers a refusal without letting it leave, so its
 * transaction commits the record alone. It is clean only while listed. It also has a read-only read
 * of its own, as many {@code Change}s do: that method records nothing, so the rule still passes the
 * class while it is listed.
 */
@Transactional
public class AnswersAlikeChange {

    private final Ledgers ledgers;
    private final AuditLog auditLog;

    /**
     * @param ledgers the ledgers
     * @param auditLog the audit trail
     */
    public AnswersAlikeChange(Ledgers ledgers, AuditLog auditLog) {
        this.ledgers = ledgers;
        this.auditLog = auditLog;
    }

    /**
     * Counts the ledgers, in a read-only transaction of its own.
     *
     * @return how many ledgers there are
     */
    @Transactional(readOnly = true)
    public long count() {
        return ledgers.count();
    }

    /** Records a refusal raised before anything changed, and answers as if it succeeded. */
    public void apply() {
        if (ledgers.count() == 0) {
            auditLog.recordRefusal();
        }
    }
}
