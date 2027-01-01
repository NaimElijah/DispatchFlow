package com.dispatchflow.planning.application.port.out.solvejob;

import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Where solve jobs are kept, the {@code solve_job} queue, with each job's result and failure (DL
 * §3.6, §9.7, ADR-051, ADR-052). The persistence adapter loads a job whole, which its
 * {@code @PostLoad} check checks (ADR-126), and stores the events it raised with the change
 * (ADR-064).
 *
 * <p>Nothing stores a job's input yet, so the two methods that erase it are not built; every other
 * method is built. The watchdog, startup recovery and the midnight job, which the methods below
 * name, are not built yet.
 */
public interface SolveJobRepository {

    /**
     * Finds a job by its ID.
     *
     * @param id the job
     * @return the job, or empty when no job has the ID
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored job breaks its load check
     */
    Optional<SolveJob> find(JobId id);

    /**
     * Adds a newly queued job, in the caller's transaction, beside the change that created it (DL
     * §6.1). A partial unique index backs one queued or started re-optimization per plan (BR-38),
     * and another one queued or started daily job per plan, which the plan's status already keeps,
     * so its violation is a bug that passes through (ADR-187).
     *
     * <p>It writes at once everything the caller's transaction holds unwritten. So a use case saves
     * the aggregate whose command queued the job before it calls this: written here, that change
     * would not move its version when the aggregate is saved, and that save would fail.
     *
     * @param job the job, never saved
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code
     *     ReoptimizationAlreadyRunning} when the index finds another, a race the lock missed. The
     *     index refuses the insert itself, so the caller's transaction can't go on, and rolls back
     */
    void add(SolveJob job);

    /**
     * Saves a changed job with its version check, and stores the events it raised, in the caller's
     * transaction (BR-76). Its worker, the watchdog, startup recovery and the midnight job may
     * race; the loser's save fails (DL §11).
     *
     * @param job the job, at the version it was loaded at
     * @throws StaleVersion when the job changed since it was loaded
     */
    void save(SolveJob job);

    /**
     * Reads a lane's queued and started jobs under the lane's advisory lock, which the caller's
     * transaction holds until it commits (BR-38, BR-112, DL §5). It is the only caller of {@code
     * LaneCapacity.readUnderLock}. It must run in the caller's read-write transaction, and is
     * refused without one, because a lock released before the caller's write would guard nothing.
     *
     * @param lane the lane a new job joins
     * @return the lane's capacity
     */
    LaneCapacity readCapacityUnderLock(Lane lane);

    /**
     * Locks the lane's oldest queued job for the caller's transaction, so no other worker takes it,
     * and returns it (ADR-051). The caller claims it in that transaction, so the call must run in a
     * read-write one, and is refused without it.
     *
     * @param lane the worker's lane
     * @return the job, or empty when the lane has none queued, or when every job it has queued is
     *     locked by another transaction, which this call skips rather than waits for
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored job breaks its load check
     */
    Optional<SolveJob> lockOldestQueued(Lane lane);

    /**
     * Lists every job queued, building its matrix or running, in any lane, which the watchdog and
     * startup recovery check (BR-32, BR-74, BR-85, BR-112, NFR-12).
     *
     * @return the jobs, oldest first
     */
    List<JobId> listUnfinished();

    /**
     * Lists every job of a date's plans that is queued, building its matrix or running, which the
     * midnight job fails first (BR-128).
     *
     * @param date the date that just ended
     * @return the jobs, oldest first
     */
    List<JobId> listUnfinishedOn(DeliveryDate date);

    /**
     * Blanks every coordinate in the stored inputs of the solve jobs of every plan dated before a
     * cutoff, in the caller's transaction: the orders' and the depots' locations, the matrix's list
     * of locations, and a re-optimization's positions with each of its position rows whole, its
     * seconds and metres included, because a row's travel times to known places locate its position
     * (NFR-257, NFR-260, ADR-121). The inputs keep everything else, so a job's result and failure
     * still read. An input already blanked is left as it is, so a second run blanks nothing.
     *
     * <p>To Be Implemented.
     *
     * @param cutoff the first date whose plans' jobs keep their coordinates: today less 90 Israel
     *     calendar days (ADR-088)
     * @return how many jobs' inputs were blanked
     */
    int eraseCoordinatesDatedBefore(DeliveryDate cutoff);

    /**
     * Blanks every vehicle position received before a cutoff in the stored inputs of
     * re-optimization jobs, with the position row that starts from it, whole: its point, seconds
     * and metres, because a row's travel times to known places locate its position. It runs in the
     * caller's transaction, as Live Operations deletes the positions themselves (NFR-184, NFR-260,
     * ADR-121). A position already blanked is left as it is.
     *
     * <p>To Be Implemented.
     *
     * @param cutoff the first receipt time whose positions are kept: now less 7 Israel calendar
     *     days, the same wall-clock time on the date 7 days earlier (ADR-088)
     * @return how many jobs' inputs had a position blanked
     */
    int erasePositionsReceivedBefore(Instant cutoff);
}
