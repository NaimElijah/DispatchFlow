package com.dispatchflow.planning.domain.plan;

import com.dispatchflow.planning.domain.PlanningError;
import com.dispatchflow.planning.domain.PlanningError.CapacityForAnotherLane;
import com.dispatchflow.planning.domain.PlanningError.InvalidSolveStats;
import com.dispatchflow.planning.domain.PlanningError.JobAlreadyEnded;
import com.dispatchflow.planning.domain.PlanningError.JobNotBuildingMatrix;
import com.dispatchflow.planning.domain.PlanningError.JobNotQueued;
import com.dispatchflow.planning.domain.PlanningError.JobNotRunning;
import com.dispatchflow.planning.domain.PlanningError.ReoptimizationAlreadyRunning;
import com.dispatchflow.planning.domain.PlanningError.ResultForAnotherLane;
import com.dispatchflow.planning.domain.PlanningError.SolveQueueFull;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.basis.ProposalBasis;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.solution.ObjectiveTerms;
import com.dispatchflow.planning.domain.solution.ReoptimizationResult;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveResult;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.ValidatedSolution;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailed;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.SolveSucceeded;
import com.dispatchflow.shared.AggregateRoot;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.StoredLists;
import com.dispatchflow.shared.StoredStateInvalid;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One queued or running call to the optimizer for a plan, in one of two lanes (DL §4.4, §9.2, §17).
 * It moves queued → building the matrix → running → succeeded, and fails from any of the first three;
 * once ended it never changes (DL §11). Its lane's worker, the watchdog, startup recovery and the
 * midnight job all end it through this class's methods, so the plan's reaction is written once (DL
 * §7.1). Only the daily lane's worker does so until the re-optimization lane's worker and the other
 * three are built.
 *
 * <p>Each phase before the end has a deadline, which {@link #expireIfOverdue} checks: 5 minutes in
 * the queue (BR-112), 2 minutes to build the matrix (ADR-101), and the limit plus 30 seconds of
 * search (BR-32, BR-84). A daily job keeps its validated result for its plan to apply; a
 * re-optimization creates a {@link ReoptimizationProposal}.
 *
 * <p>A command's {@code now} before the job's latest recorded time, as a clock stepped back would
 * give, counts as that time, so the job always loads again (ADR-112).
 *
 * <p>It is mapped for JPA (ADR-126, ADR-127): its key is its {@code JobId}'s UUID; its phase is a kind
 * column beside the times each phase keeps and a failure's reason; a failure's violations are a
 * table of their own; and a daily job's result is four tables, its routes, their stops flattened by
 * both positions, its drops and its excluded vehicles, which only a succeeded daily job fills. A
 * succeeded daily job also keeps its objective's seven terms and its search's stats in columns of
 * its own, and a failed job keeps the stats when the optimizer answered (NFR-11, ADR-187). Every
 * command changes these in place and ends by checking the invariants at rest.
 */
@Entity
@Table(schema = "planning", name = "solve_job")
public class SolveJob extends AggregateRoot {

    /** The longest a job waits in its queue (BR-112). */
    public static final Duration QUEUE_WAIT = Duration.ofMinutes(5);

    /** The longest a job may take to build its matrix; a starting value (ADR-101). */
    public static final Duration MATRIX_DEADLINE = Duration.ofMinutes(2);

    /** How long a search may run past its limit before the job has failed (BR-32, BR-84, ADR-051). */
    public static final Duration OVERRUN_GRACE = Duration.ofSeconds(30);

    /** Where a job is in its lifecycle (DL §9.2). */
    public sealed interface Phase {

        /** Waiting in its lane's queue. */
        record Queued() implements Phase {}

        /**
         * Claimed by its lane's worker, which is building the travel-time matrix. This time is not
         * part of the search limit (BR-75), but it is part of the time a re-optimization takes to
         * show its preview (NFR-07).
         *
         * @param claimedAt when the worker claimed it
         */
        record BuildingMatrix(Instant claimedAt) implements Phase {

            /** Checks the time is present. */
            public BuildingMatrix {
                Objects.requireNonNull(claimedAt, "claimedAt");
            }
        }

        /**
         * The search is running.
         *
         * @param claimedAt when the worker claimed it
         * @param searchStartedAt when the search started, from which the limit runs (BR-75)
         */
        record Running(Instant claimedAt, Instant searchStartedAt) implements Phase {

            /** Checks both times are present. */
            public Running {
                Objects.requireNonNull(claimedAt, "claimedAt");
                Objects.requireNonNull(searchStartedAt, "searchStartedAt");
            }
        }

        /**
         * It ended with a validated result.
         *
         * @param claimedAt when the worker claimed it
         * @param searchStartedAt when the search started
         * @param endedAt when it ended
         */
        record Succeeded(Instant claimedAt, Instant searchStartedAt, Instant endedAt) implements Phase {

            /** Checks every time is present. */
            public Succeeded {
                Objects.requireNonNull(claimedAt, "claimedAt");
                Objects.requireNonNull(searchStartedAt, "searchStartedAt");
                Objects.requireNonNull(endedAt, "endedAt");
            }
        }

        /**
         * It ended without a result.
         *
         * @param failure why
         * @param stats how the search ran up to the failure, when the optimizer answered: a
         *     validator's rejection, the optimizer's own failure, or a result the worker refused;
         *     empty when no usable answer came (NFR-11)
         * @param endedAt when it ended
         */
        record Failed(SolveFailure failure, Optional<SolveStats> stats, Instant endedAt) implements Phase {

            /** Checks every part is present, the stats possibly empty. */
            public Failed {
                Objects.requireNonNull(failure, "failure");
                Objects.requireNonNull(stats, "stats");
                Objects.requireNonNull(endedAt, "endedAt");
            }
        }

        /**
         * Rebuilds a phase from the job's stored columns and its stored violations, and runs every
         * check the job's load runs on it. The job's own getter calls it, and so does the module's read
         * side, which loads no job (ADR-178 decision 3). Nothing else may.
         *
         * @param kind the stored phase's name
         * @param requestedAt when the job was requested, which no time of the phase is before
         * @param claimedAt when the worker claimed a job that is building its matrix, running or
         *     succeeded
         * @param searchStartedAt when a running or succeeded job's search started
         * @param endedAt when a succeeded or failed job ended
         * @param failureReason why a failed job failed
         * @param violations the violations a failed job stores, in order; empty for any other
         * @param stats how an ended job's search ran, if its row keeps any; a failed phase carries them
         * @return the phase, with what it keeps
         * @throws StoredStateInvalid when no phase has the name, the columns are not exactly the ones
         *     that phase keeps, its times are out of order, or its violations or stats don't fit it
         */
        static Phase ofStored(
                String kind,
                Instant requestedAt,
                @Nullable Instant claimedAt,
                @Nullable Instant searchStartedAt,
                @Nullable Instant endedAt,
                @Nullable SolveFailureReason failureReason,
                List<Violation> violations,
                Optional<SolveStats> stats) {
            PhaseKind phaseKind = Arrays.stream(PhaseKind.values())
                    .filter(known -> known.name().equals(kind))
                    .findFirst()
                    .orElseThrow(() -> invalid(PHASE_IS_KNOWN));
            boolean failed = phaseKind == PhaseKind.FAILED;
            boolean searched = phaseKind == PhaseKind.RUNNING || phaseKind == PhaseKind.SUCCEEDED;
            boolean claimed = searched || phaseKind == PhaseKind.BUILDING_MATRIX;
            boolean ended = failed || phaseKind == PhaseKind.SUCCEEDED;
            if (claimed != (claimedAt != null)
                    || searched != (searchStartedAt != null)
                    || ended != (endedAt != null)
                    || failed != (failureReason != null)) {
                throw invalid(PHASE_KEEPS_ITS_OWN_PARTS);
            }
            if (!failed && !violations.isEmpty()) {
                throw invalid(VIOLATIONS_ONLY_WHEN_FAILED);
            }
            if (!ended && stats.isPresent()) {
                throw invalid(STATS_ONLY_ONCE_ENDED);
            }
            if (!violations.isEmpty()
                    && stats.isPresent()
                    && stats.get().reachedCount().isEmpty()) {
                throw invalid(SOLUTION_KEEPS_ITS_REPLAY_COUNT);
            }
            Phase phase = switch (phaseKind) {
                case QUEUED -> new Queued();
                case BUILDING_MATRIX -> new BuildingMatrix(requireStored(claimedAt));
                case RUNNING -> new Running(requireStored(claimedAt), requireStored(searchStartedAt));
                case SUCCEEDED ->
                    new Succeeded(requireStored(claimedAt), requireStored(searchStartedAt), requireStored(endedAt));
                case FAILED ->
                    new Failed(
                            SolveFailure.ofStored(requireStored(failureReason), violations),
                            stats,
                            requireStored(endedAt));
            };
            if (!areTimesInOrder(requestedAt, phase)) {
                throw invalid(TIMES_IN_ORDER);
            }
            return phase;
        }
    }

    private static final String OBJECTIVE_ONLY_WHEN_DAILY_SUCCEEDED =
            "a succeeded daily job keeps its objective, and only it does";
    private static final String STATS_ONLY_ONCE_ENDED =
            "a succeeded daily job keeps its stats, and only an ended job has any";
    private static final String BASIS_ONLY_FOR_REOPTIMIZATION =
            "a basis revision belongs to a re-optimization, and only to one";
    private static final String REOPTIMIZATION_LIMIT = "a re-optimization's limit is 20 seconds";
    private static final String RESULT_ONLY_WHEN_DAILY_SUCCEEDED =
            "a result belongs to a succeeded daily job, and only to one";
    private static final String PHASE_IS_KNOWN = "the stored phase has no known name";
    private static final String PHASE_KEEPS_ITS_OWN_PARTS =
            "a phase keeps exactly its own times and a failure's reason";
    private static final String TIMES_IN_ORDER = "the phase's times are out of order";
    private static final String VIOLATIONS_ONLY_WHEN_FAILED = "violations belong to a failed job";
    private static final String SOLUTION_KEEPS_ITS_REPLAY_COUNT =
            "a job that kept or refused a solution keeps the count that replays its search";

    /** Which {@link Phase} a job is in. */
    private enum PhaseKind {
        QUEUED,
        BUILDING_MATRIX,
        RUNNING,
        SUCCEEDED,
        FAILED
    }

    @Id
    private UUID id;

    @Column(name = "plan_id")
    private PlanId plan;

    @Enumerated(EnumType.STRING)
    private Lane lane;

    private SolverName solver;

    // PostgreSQL reserves "limit".
    @Column(name = "solve_limit")
    private SolveLimit limit;

    private Seed seed;

    private @Nullable RevisionNo basisRevision;

    private Instant requestedAt;

    @Enumerated(EnumType.STRING)
    private PhaseKind phase;

    private @Nullable Instant claimedAt;

    private @Nullable Instant searchStartedAt;

    private @Nullable Instant endedAt;

    @Enumerated(EnumType.STRING)
    private @Nullable SolveFailureReason failureReason;

    @ElementCollection
    @CollectionTable(
            schema = "planning",
            name = "solve_job_violation",
            joinColumns = @JoinColumn(name = "solve_job_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredViolation> failureViolations = new ArrayList<>();

    @ElementCollection
    @CollectionTable(schema = "planning", name = "solve_job_route", joinColumns = @JoinColumn(name = "solve_job_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredSolvedRoute> resultRoutes = new ArrayList<>();

    @ElementCollection
    @CollectionTable(schema = "planning", name = "solve_job_stop", joinColumns = @JoinColumn(name = "solve_job_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredSolvedStop> resultStops = new ArrayList<>();

    @ElementCollection
    @CollectionTable(schema = "planning", name = "solve_job_drop", joinColumns = @JoinColumn(name = "solve_job_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredDroppedOrder> resultDropped = new ArrayList<>();

    @ElementCollection
    @CollectionTable(
            schema = "planning",
            name = "solve_job_excluded_vehicle",
            joinColumns = @JoinColumn(name = "solve_job_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<ExcludedVehicle> resultExcluded = new ArrayList<>();

    @Embedded
    @AttributeOverride(name = "travel", column = @Column(name = "objective_travel"))
    @AttributeOverride(name = "drops", column = @Column(name = "objective_drops"))
    @AttributeOverride(name = "doorWindow", column = @Column(name = "objective_door_window"))
    @AttributeOverride(name = "fixedVehicles", column = @Column(name = "objective_fixed_vehicles"))
    @AttributeOverride(name = "lateness", column = @Column(name = "objective_lateness"))
    @AttributeOverride(name = "orphanedStops", column = @Column(name = "objective_orphaned_stops"))
    @AttributeOverride(name = "movedStops", column = @Column(name = "objective_moved_stops"))
    private @Nullable ObjectiveTerms resultObjective;

    @Embedded
    private @Nullable StoredStats stats;

    /**
     * The columns a job's {@link SolveStats} are stored in. The stats' replay count is optional,
     * which an embeddable record can't hold, so its two parts are nullable columns, set together or
     * not at all (V18), and {@link #toSolveStats()} builds the record every caller sees. It is
     * public only for the module's read side, which selects it and calls that getter; only
     * Hibernate and this job make one (ADR-178 decision 2).
     */
    @Embeddable
    public static class StoredStats {

        @Column(name = "solver_version")
        private String solverVersion;

        @Enumerated(EnumType.STRING)
        @Column(name = "reached_counted")
        private SolveStats.@Nullable Counted reachedCounted;

        @Column(name = "reached_count")
        private @Nullable Long reachedCount;

        @Column(name = "search_time")
        private Duration searchTime;

        /** For Hibernate, which sets the fields from the stored row. */
        protected StoredStats() {}

        private StoredStats(SolveStats stats) {
            this.solverVersion = stats.solverVersion();
            this.reachedCounted =
                    stats.reachedCount().map(SolveStats.Reached::counted).orElse(null);
            this.reachedCount =
                    stats.reachedCount().map(SolveStats.Reached::count).orElse(null);
            this.searchTime = stats.searchTime();
        }

        /**
         * The stats these columns store.
         *
         * @return the stats
         * @throws StoredStateInvalid when only one part of the replay count is stored, or a stored value
         *     is refused by its own rules
         */
        public SolveStats toSolveStats() {
            if ((reachedCounted == null) != (reachedCount == null)) {
                throw new StoredStateInvalid(SolveStats.class, "a replay count is stored whole or not at all");
            }
            return StoredStateInvalid.restoreOrThrow(SolveStats.class, () -> {
                Optional<SolveStats.Reached> reached = reachedCounted == null || reachedCount == null
                        ? Optional.empty()
                        : Optional.of(new SolveStats.Reached(reachedCounted, reachedCount));
                return new SolveStats(solverVersion, reached, searchTime);
            });
        }
    }

    /** For Hibernate, which sets the fields from the stored rows and then runs {@link #checkStored}. */
    protected SolveJob() {}

    private SolveJob(
            JobId id,
            PlanId plan,
            Lane lane,
            SolverName solver,
            SolveLimit limit,
            Seed seed,
            @Nullable RevisionNo basisRevision,
            Instant requestedAt) {
        super();
        this.id = id.value();
        this.plan = plan;
        this.lane = lane;
        this.solver = solver;
        this.limit = limit;
        this.seed = seed;
        this.basisRevision = basisRevision;
        this.requestedAt = requestedAt;
        this.phase = PhaseKind.QUEUED;
    }

    /**
     * Queues a job. {@link Plan} calls it, so a daily job is queued only as its plan starts
     * solving, and a re-optimization only for a published plan (FR-35).
     *
     * @param id the new job's ID
     * @param plan the plan it solves
     * @param lane its lane
     * @param solver the solver it runs (FR-20)
     * @param limit its search limit
     * @param seed its seed (NFR-13)
     * @param basisRevision the revision a re-optimization starts from; empty for a daily solve
     * @param capacity the lane's queue, read under its lock
     * @param now the time of the request
     * @return the queued job
     * @throws RuleViolation with {@link CapacityForAnotherLane} when the capacity was read for another
     *     lane, {@link ReoptimizationAlreadyRunning} for a re-optimization when the plan already
     *     has one queued or started (BR-38), or {@link SolveQueueFull} when the lane holds 5 queued
     *     jobs (BR-112)
     */
    static SolveJob queue(
            JobId id,
            PlanId plan,
            Lane lane,
            SolverName solver,
            SolveLimit limit,
            Seed seed,
            Optional<RevisionNo> basisRevision,
            LaneCapacity capacity,
            Instant now) {
        if (capacity.lane() != lane) {
            throw new RuleViolation(new CapacityForAnotherLane(lane, capacity.lane()));
        }
        if (lane == Lane.REOPTIMIZATION && capacity.holdsAJobOf(plan)) {
            throw new RuleViolation(new ReoptimizationAlreadyRunning(plan));
        }
        if (capacity.isFull()) {
            throw new RuleViolation(new SolveQueueFull(lane, LaneCapacity.QUEUE_LIMIT));
        }
        return new SolveJob(id, plan, lane, solver, limit, seed, basisRevision.orElse(null), now);
    }

    /**
     * Checks the job as Hibernate loaded it (ADR-126 decision 8): a basis revision on every
     * re-optimization and no other job, a re-optimization's 20-second limit, a result and an
     * objective only on a succeeded daily job, which keeps both and its stats, stats only on an
     * ended job, a replay count on the stats of a kept or refused solution, violations only on a
     * failed job, and the phase's times in order, after rebuilding its phase and its result.
     *
     * @throws StoredStateInvalid when a stored list has a gap in its positions, the stored state
     *     breaks one of them, or a stored value is refused
     */
    @PostLoad
    void checkStored() {
        brokenRule().ifPresent(broken -> {
            throw invalid(broken);
        });
    }

    /**
     * Its lane's worker claims it and starts building the matrix (DL §9.2).
     *
     * @param now the time of the claim
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, or {@link JobNotQueued} when it
     *     is not queued
     */
    public void claim(Instant now) {
        requireNotEnded();
        if (phase != PhaseKind.QUEUED) {
            throw new RuleViolation(new JobNotQueued(id()));
        }
        storePhase(new Phase.BuildingMatrix(laterOfNowAndLastRecordedTime(now)));
        requireInvariants();
    }

    /**
     * The matrix is ready and the search starts; the limit runs from now (BR-75).
     *
     * @param now when the search started
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, or {@link JobNotBuildingMatrix}
     *     when it is not building its matrix
     */
    public void startSearch(Instant now) {
        requireNotEnded();
        if (!(phase() instanceof Phase.BuildingMatrix building)) {
            throw new RuleViolation(new JobNotBuildingMatrix(id()));
        }
        storePhase(new Phase.Running(building.claimedAt(), laterOfNowAndLastRecordedTime(now)));
        requireInvariants();
    }

    /**
     * A daily solve returned a validated solution, which the job keeps for its plan (BR-15). Raises
     * {@link SolveSucceeded}. It keeps the solution's routes, drops and excluded vehicles (FR-197),
     * with the objective and the stats the answer carried (NFR-11).
     * Its routes and drops are checked as a proposal's are, so a result its plan could never hold
     * fails the job instead of leaving the plan solving (ADR-112): the worker then fails it with
     * {@code SolveFailure.rejected}, naming the broken rule as the validator does, BR-07 with the order
     * or BR-39 with the vehicle or the driver. The worker asks {@code Plan.locksBrokenBy} first, and
     * fails the job with {@code SolveFailure.lockNotHonoured} when a lock isn't kept (FR-238).
     *
     * @param solution the validated solution
     * @param objective the solution's objective, term by term
     * @param stats how the search ran
     * @param now when it ended
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, {@link ResultForAnotherLane} for a
     *     re-optimization, {@link JobNotRunning} when its search is not running, {@link
     *     InvalidSolveStats} when the stats have no count to replay the search by (NFR-13), or {@link
     *     PlanningError.OrderAlreadyInPlan} (BR-07), {@link PlanningError.VehicleRoutedTwice} or {@link
     *     PlanningError.DriverRoutedTwice} (BR-39) for a solution no plan could hold
     */
    public void succeed(ValidatedSolution solution, ObjectiveTerms objective, SolveStats stats, Instant now) {
        requireNotEnded();
        requireLane(Lane.DAILY);
        Phase.Running running = requireRunning();
        if (stats.reachedCount().isEmpty()) {
            throw new RuleViolation(new InvalidSolveStats());
        }
        Optional<PlanningError> broken = SolutionShape.ruleBrokenBy(solution.routes(), solution.dropped(), List.of());
        if (broken.isPresent()) {
            throw new RuleViolation(broken.get());
        }
        Instant ended = laterOfNowAndLastRecordedTime(now);
        storeResult(
                new SolveResult(solution.routes(), solution.dropped(), solution.excludedVehicles(), objective, stats));
        endSucceeded(running, ended);
        requireInvariants();
    }

    /**
     * A re-optimization returned a validated solution, which becomes a proposal waiting for a
     * dispatcher (FR-36, FR-255). Raises {@link SolveSucceeded}.
     *
     * @param proposalId the new proposal's ID
     * @param reoptimization the validated solution and the preview's facts
     * @param now when it ended
     * @return the new proposal, created in the same transaction (DL §6.1)
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, {@link ResultForAnotherLane} for a
     *     daily solve, {@link JobNotRunning} when its search is not running, or {@link
     *     PlanningError.OrderAlreadyInPlan} (BR-07), {@link PlanningError.VehicleRoutedTwice} or
     *     {@link PlanningError.DriverRoutedTwice} (BR-39) for a solution no plan could hold
     */
    public ReoptimizationProposal succeed(ProposalId proposalId, ReoptimizationResult reoptimization, Instant now) {
        requireNotEnded();
        requireLane(Lane.REOPTIMIZATION);
        Phase.Running running = requireRunning();
        RevisionNo revision = Objects.requireNonNull(basisRevision, "a re-optimization has a basis revision");
        Instant ended = laterOfNowAndLastRecordedTime(now);
        ReoptimizationProposal proposal = ReoptimizationProposal.create(
                proposalId, plan, id(), new ProposalBasis(revision, reoptimization.factsAt()), reoptimization, ended);
        endSucceeded(running, ended);
        requireInvariants();
        return proposal;
    }

    /**
     * Fails the job and keeps no stats. The worker calls it when it has no answer to record, and
     * startup recovery and the midnight job will once they are built (FR-65, BR-74, BR-85, BR-128).
     * The watchdog fails a job through {@link #expireIfOverdue} instead. Any phase before the end
     * may fail. Raises {@link SolveFailed}.
     *
     * @param failure why
     * @param now when it failed
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended
     */
    public void fail(SolveFailure failure, Instant now) {
        fail(failure, Optional.empty(), now);
    }

    /**
     * The job failed, keeping how its search ran when the optimizer answered: a validator's
     * rejection, the optimizer's own failure, or a result the worker refused (FR-65, NFR-11). Any
     * phase before the end may fail. Raises {@link SolveFailed}.
     *
     * @param failure why
     * @param stats how the search ran up to the failure; empty when no usable answer came
     * @param now when it failed
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, or {@link InvalidSolveStats}
     *     when a failure that refused a solution, which lists violations, comes with stats that have
     *     no count to replay its search by (NFR-13, ADR-198)
     */
    public void fail(SolveFailure failure, Optional<SolveStats> stats, Instant now) {
        Objects.requireNonNull(stats, "stats");
        requireNotEnded();
        // A failure that lists violations refused a solution, which the count replays (NFR-13).
        if (!failure.violations().isEmpty()
                && stats.isPresent()
                && stats.get().reachedCount().isEmpty()) {
            throw new RuleViolation(new InvalidSolveStats());
        }
        endFailed(failure, stats, laterOfNowAndLastRecordedTime(now));
        requireInvariants();
    }

    /**
     * The watchdog's check: fails the job when it is past its phase's deadline, raising {@link
     * SolveFailed}, and otherwise changes nothing (BR-32, BR-84, BR-112, ADR-101). A job is overdue
     * strictly after its deadline.
     *
     * @param now the watchdog's time
     * @throws RuleViolation with {@link JobAlreadyEnded} once ended, so a watchdog that lost a race
     *     stops (DL §11)
     */
    public void expireIfOverdue(Instant now) {
        requireNotEnded();
        Instant deadline;
        SolveFailureReason reason;
        Phase current = phase();
        if (current instanceof Phase.BuildingMatrix building) {
            deadline = building.claimedAt().plus(MATRIX_DEADLINE);
            reason = SolveFailureReason.MATRIX_TOO_LONG;
        } else if (current instanceof Phase.Running running) {
            deadline = running.searchStartedAt().plus(limit.duration()).plus(OVERRUN_GRACE);
            reason = SolveFailureReason.OVERRAN;
        } else {
            deadline = requestedAt.plus(QUEUE_WAIT);
            reason = SolveFailureReason.QUEUED_TOO_LONG;
        }
        if (now.isAfter(deadline)) {
            endFailed(SolveFailure.of(reason), Optional.empty(), now);
            requireInvariants();
        }
    }

    /**
     * The job's ID.
     *
     * @return the ID
     */
    public JobId id() {
        return JobId.of(id);
    }

    /**
     * The plan it solves.
     *
     * @return the plan's ID
     */
    public PlanId plan() {
        return plan;
    }

    /**
     * The daily result it keeps, for its plan to apply (ADR-101).
     *
     * @return the result, with its objective and stats, once a daily job succeeded; otherwise empty
     */
    public Optional<SolveResult> result() {
        if (!keepsResult()) {
            return Optional.empty();
        }
        return Optional.of(new SolveResult(
                StoredSolvedRoute.assemble(resultRoutes, resultStops),
                resultDropped.stream().map(StoredDroppedOrder::toDroppedOrder).toList(),
                resultExcluded,
                Objects.requireNonNull(resultObjective, "a succeeded daily job keeps its objective"),
                Objects.requireNonNull(stats, "a succeeded daily job keeps its stats")
                        .toSolveStats()));
    }

    /**
     * The job's lane.
     *
     * @return daily or re-optimization
     */
    public Lane lane() {
        return lane;
    }

    /**
     * The solver it runs (FR-20).
     *
     * @return the solver's name
     */
    public SolverName solver() {
        return solver;
    }

    /**
     * Its search limit, which runs from the start of its search (BR-75).
     *
     * @return the limit: 20 seconds for a re-optimization (BR-84)
     */
    public SolveLimit limit() {
        return limit;
    }

    /**
     * The seed it runs with (NFR-13).
     *
     * @return the seed
     */
    public Seed seed() {
        return seed;
    }

    /**
     * The plan revision a re-optimization starts from (BR-25).
     *
     * @return the revision for a re-optimization; empty for a daily job
     */
    public Optional<RevisionNo> basisRevision() {
        return Optional.ofNullable(basisRevision);
    }

    /**
     * When it was requested, from which its time in the queue runs (BR-112).
     *
     * @return the request's time
     */
    public Instant requestedAt() {
        return requestedAt;
    }

    /**
     * Where it is in its lifecycle (DL §9.2).
     *
     * @return the phase, with the times it keeps and a failure's reason, violations and stats
     */
    public Phase phase() {
        return Phase.ofStored(
                phase.name(),
                requestedAt,
                claimedAt,
                searchStartedAt,
                endedAt,
                failureReason,
                failureViolations.stream().map(StoredViolation::toViolation).toList(),
                Optional.ofNullable(stats).map(StoredStats::toSolveStats));
    }

    /**
     * Sets the kind and the times of a phase, and a failure's reason, violations and stats, in place.
     * It never clears the stats: none is stored before a job ends, and {@link #storeResult} stores a
     * success's before its phase.
     */
    private void storePhase(Phase next) {
        claimedAt = null;
        searchStartedAt = null;
        endedAt = null;
        failureReason = null;
        // Empty here: only a failed job holds violations, and nothing follows a failure. So this
        // removes no stored row, which V11 doesn't let app do on solve_job_violation.
        failureViolations.clear();
        switch (next) {
            case Phase.Queued queued -> phase = PhaseKind.QUEUED;
            case Phase.BuildingMatrix building -> {
                phase = PhaseKind.BUILDING_MATRIX;
                claimedAt = building.claimedAt();
            }
            case Phase.Running running -> {
                phase = PhaseKind.RUNNING;
                claimedAt = running.claimedAt();
                searchStartedAt = running.searchStartedAt();
            }
            case Phase.Succeeded succeeded -> {
                phase = PhaseKind.SUCCEEDED;
                claimedAt = succeeded.claimedAt();
                searchStartedAt = succeeded.searchStartedAt();
                endedAt = succeeded.endedAt();
            }
            case Phase.Failed failed -> {
                phase = PhaseKind.FAILED;
                endedAt = failed.endedAt();
                failureReason = failed.failure().reason();
                failed.failure().violations().stream().map(StoredViolation::new).forEach(failureViolations::add);
                stats = failed.stats().map(StoredStats::new).orElse(null);
            }
        }
    }

    /**
     * Fills the result's lists Hibernate loaded, which are empty until a daily job succeeds, and its
     * objective and stats.
     */
    private void storeResult(SolveResult kept) {
        StoredSolvedRoute.flatten(kept.routes(), resultRoutes, resultStops);
        kept.dropped().stream().map(StoredDroppedOrder::new).forEach(resultDropped::add);
        resultExcluded.addAll(kept.excludedVehicles());
        resultObjective = kept.objective();
        stats = new StoredStats(kept.stats());
    }

    private boolean keepsResult() {
        return lane == Lane.DAILY && phase == PhaseKind.SUCCEEDED;
    }

    private boolean storesAnyResult() {
        return !(resultRoutes.isEmpty()
                && resultStops.isEmpty()
                && resultDropped.isEmpty()
                && resultExcluded.isEmpty());
    }

    /** The time a command records: {@code now}, or the job's latest recorded time if that is later. */
    private Instant laterOfNowAndLastRecordedTime(Instant now) {
        Instant latest = switch (phase()) {
            case Phase.BuildingMatrix building -> building.claimedAt();
            case Phase.Running running -> running.searchStartedAt();
            case Phase.Succeeded succeeded -> succeeded.endedAt();
            case Phase.Failed failed -> failed.endedAt();
            case Phase.Queued queued -> requestedAt;
        };
        return TimeOrder.laterOf(now, latest);
    }

    private void requireNotEnded() {
        if (phase == PhaseKind.SUCCEEDED || phase == PhaseKind.FAILED) {
            throw new RuleViolation(new JobAlreadyEnded(id()));
        }
    }

    private void requireLane(Lane expected) {
        if (lane != expected) {
            throw new RuleViolation(new ResultForAnotherLane(id(), lane));
        }
    }

    private Phase.Running requireRunning() {
        if (!(phase() instanceof Phase.Running running)) {
            throw new RuleViolation(new JobNotRunning(id()));
        }
        return running;
    }

    private void endSucceeded(Phase.Running running, Instant now) {
        storePhase(new Phase.Succeeded(running.claimedAt(), running.searchStartedAt(), now));
        JobId job = id();
        raise(SolveSucceeded.class, id, eventId -> new SolveSucceeded(eventId, now, job, plan, lane));
    }

    private void endFailed(SolveFailure failure, Optional<SolveStats> answered, Instant now) {
        storePhase(new Phase.Failed(failure, answered, now));
        JobId job = id();
        raise(SolveFailed.class, id, eventId -> new SolveFailed(eventId, now, job, plan, lane, failure.reason()));
    }

    /**
     * Checks the state a command left against the invariants at rest (ADR-126 decision 11). Every
     * input was checked before this point, so a broken invariant here is a bug in the command, not a
     * refusal, and the error rolls its transaction back.
     */
    private void requireInvariants() {
        Optional<String> broken;
        try {
            broken = brokenRule();
        } catch (StoredStateInvalid refused) {
            // Rebuilding the phase or the result found it. Here no stored row is damaged: the command is.
            throw new AssertionError("a solve job command left a state that breaks: " + refused.detail(), refused);
        }
        broken.ifPresent(rule -> {
            throw new AssertionError("a solve job command left a state that breaks: " + rule);
        });
    }

    /**
     * The one check of the stored fields, shared by the load check and every command. It refuses a
     * gap in any list before it reads an element; then rebuilding the phase checks the phase's own
     * rules, and rebuilding the result each stored value on the way.
     */
    private Optional<String> brokenRule() {
        if (StoredLists.anyHasGap(failureViolations, resultRoutes, resultStops, resultDropped, resultExcluded)) {
            return Optional.of(StoredLists.GAP);
        }
        boolean reoptimization = lane == Lane.REOPTIMIZATION;
        if (reoptimization != (basisRevision != null)) {
            return Optional.of(BASIS_ONLY_FOR_REOPTIMIZATION);
        }
        if (reoptimization && !limit.equals(SolveLimit.REOPTIMIZATION)) {
            return Optional.of(REOPTIMIZATION_LIMIT);
        }
        if (!keepsResult() && storesAnyResult()) {
            return Optional.of(RESULT_ONLY_WHEN_DAILY_SUCCEEDED);
        }
        if (keepsResult() != (resultObjective != null)) {
            return Optional.of(OBJECTIVE_ONLY_WHEN_DAILY_SUCCEEDED);
        }
        if (keepsResult() && stats == null) {
            return Optional.of(STATS_ONLY_ONCE_ENDED);
        }
        if (keepsResult() && stats != null && stats.reachedCount == null) {
            return Optional.of(SOLUTION_KEEPS_ITS_REPLAY_COUNT);
        }
        phase();
        result();
        return Optional.empty();
    }

    private static <T> T requireStored(@Nullable T part) {
        return Objects.requireNonNull(part, "the phase keeps this part");
    }

    private static boolean areTimesInOrder(Instant requestedAt, Phase phase) {
        return switch (phase) {
            case Phase.Queued queued -> true;
            case Phase.BuildingMatrix building -> !building.claimedAt().isBefore(requestedAt);
            case Phase.Running running ->
                !running.claimedAt().isBefore(requestedAt)
                        && !running.searchStartedAt().isBefore(running.claimedAt());
            case Phase.Succeeded succeeded ->
                !succeeded.claimedAt().isBefore(requestedAt)
                        && !succeeded.searchStartedAt().isBefore(succeeded.claimedAt())
                        && !succeeded.endedAt().isBefore(succeeded.searchStartedAt());
            case Phase.Failed failed -> !failed.endedAt().isBefore(requestedAt);
        };
    }

    private static StoredStateInvalid invalid(String detail) {
        return new StoredStateInvalid(SolveJob.class, detail);
    }
}
