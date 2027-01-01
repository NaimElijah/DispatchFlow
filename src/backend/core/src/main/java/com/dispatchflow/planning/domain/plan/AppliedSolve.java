package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.basis.SolveBasis;
import java.time.Instant;
import java.util.Objects;

/**
 * The last daily solve whose result the plan applied, and when it applied it. A failed later solve
 * keeps it, so the plan returns to ready (BR-59). Publishing reads its two times: an order placed
 * after the request, or changed between the request and the apply, refuses publishing (BR-71,
 * FR-317, ADR-101).
 *
 * @param basis the solve
 * @param appliedAt when the plan applied its result
 */
public record AppliedSolve(SolveBasis basis, Instant appliedAt) {

    /** Checks both parts are present. */
    public AppliedSolve {
        Objects.requireNonNull(basis, "basis");
        Objects.requireNonNull(appliedAt, "appliedAt");
    }

    /**
     * Whether an order refuses publishing because it was placed after this solve's request, or last
     * changed after the request and no later than the apply (BR-71, FR-317).
     *
     * @param order the date's order
     * @return {@code true} when it was placed after the request, or changed while the plan solved
     */
    boolean didOrderChangeDuringSolve(DateOrder order) {
        Instant requestedAt = basis.requestedAt();
        boolean placedLate = order.placedAt().isAfter(requestedAt);
        boolean changedWhileSolving = order.lastChangedAt().isAfter(requestedAt)
                && !order.lastChangedAt().isAfter(appliedAt);
        return placedLate || changedWhileSolving;
    }
}
