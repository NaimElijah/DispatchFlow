package com.dispatchflow.archfixture.theta.application.api;

/**
 * The audit port, named like production's, through which the fixtures record a success or a
 * refusal.
 */
public interface AuditLog {

    /** Records that a call succeeded. */
    void recordSuccess();

    /** Records that a call was refused. */
    void recordRefusal();
}
