package com.dispatchflow.web.security;

/**
 * A call that sent both an {@code If-Match} and an {@code If-None-Match} to an operation that takes
 * both and allows exactly one (ADR-157 decision 1). {@code ContractErrorHandler} answers it 400
 * with an {@code INVALID_VALUE} item naming {@code If-None-Match}, and records the refused changing
 * call. It carries no value, so nothing personal can reach a log.
 */
public final class ConflictingPreconditions extends RuntimeException {

    /** Creates the refusal. */
    public ConflictingPreconditions() {
        super("both If-Match and If-None-Match were sent");
    }
}
