package com.dispatchflow.planning.application.port.out.solvejob;

import com.dispatchflow.planning.domain.solution.ObjectiveTerms;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import java.util.Objects;
import java.util.Optional;

/**
 * The optimizer's answer to a daily solve: a solution its validator accepted, or why the solve
 * failed (BR-15, BR-57, FR-65). The optimizer adapter builds it, and is the only builder of the
 * {@code ValidationReport} a {@link ValidatedSolution} comes from (DL §13).
 */
public sealed interface DailyAnswer {

    /**
     * The validator accepted the solution (BR-15). The adapter builds the report's excluded
     * vehicles from the optimizer's {@code Solved.excluded}, each exclusion mapped one to one into
     * an {@code ExclusionCause}, so the solution names them (FR-197).
     *
     * <p>{@code RunSolveJob} passes the objective and the stats to {@code SolveJob.succeed}, whose
     * {@code SolveResult} keeps them (NFR-11). When the job fails instead, because the solution
     * breaks a lock or no plan could hold it (FR-238, ADR-112), it keeps the stats alone.
     *
     * @param solution the validated routes, drops and excluded vehicles
     * @param objective the shared objective's terms, as the optimizer scored the solution (BR-09,
     *     NFR-11)
     * @param stats how the search ran (NFR-11, NFR-13)
     */
    record Solved(ValidatedSolution solution, ObjectiveTerms objective, SolveStats stats) implements DailyAnswer {

        /** Checks every part is present. */
        public Solved {
            Objects.requireNonNull(solution, "solution");
            Objects.requireNonNull(objective, "objective");
            Objects.requireNonNull(stats, "stats");
        }
    }

    /**
     * The solve failed: the optimizer gave no usable answer, its solver failed or found no solution
     * within its budget, or its validator rejected the solution with every violation (FR-65,
     * BR-57). No usable answer means that it was unreachable, overran, answered with an error
     * status that isn't a refusal of the request, or sent an answer that can't be read.
     *
     * <p>The optimizer's own {@code Failed} outcome, its solver failed or found no solution within
     * its budget, comes with a closed kind, {@code SOLVER_FAILED} or {@code
     * NO_SOLUTION_WITHIN_BUDGET}, which the adapter maps to the {@code SolveFailureReason} of the
     * same name (FR-65, ADR-121), never to {@code VALIDATOR_REJECTED}, which carries every
     * violation.
     *
     * <p>{@code RunSolveJob} passes the stats to {@code SolveJob.fail}, which keeps them beside the
     * failure (NFR-11).
     *
     * @param failure why
     * @param stats how the search ran, up to its failure, for a validator rejection or the
     *     optimizer's own failure; empty when there was no usable answer (NFR-11)
     */
    record Failed(SolveFailure failure, Optional<SolveStats> stats) implements DailyAnswer {

        /** Checks both parts are present, the stats possibly empty. */
        public Failed {
            Objects.requireNonNull(failure, "failure");
            Objects.requireNonNull(stats, "stats");
        }
    }
}
