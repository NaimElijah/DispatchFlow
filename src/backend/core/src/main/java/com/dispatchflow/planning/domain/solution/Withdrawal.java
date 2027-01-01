package com.dispatchflow.planning.domain.solution;

import com.dispatchflow.planning.events.WithdrawalCause;
import java.util.Objects;

/**
 * Marks a route whose vehicle a re-optimization withdrew mid-route, after it had made stops
 * (FR-267). Such a route keeps those stops, never returns (FR-268), and doesn't count under BR-39.
 *
 * @param cause why the vehicle was withdrawn (FR-271)
 */
public record Withdrawal(WithdrawalCause cause) {

    /** Checks the cause is present. */
    public Withdrawal {
        Objects.requireNonNull(cause, "cause");
    }
}
