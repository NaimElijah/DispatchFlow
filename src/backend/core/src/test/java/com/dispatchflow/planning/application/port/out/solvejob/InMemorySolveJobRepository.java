package com.dispatchflow.planning.application.port.out.solvejob;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.planning.domain.plan.LaneCapacity;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainEvent;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.SaveEvents;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Planning's solve jobs, in memory, for application tests. It keeps the instances it is given:
 *
 * <ul>
 *   <li>{@link #add} and {@link #save} publish a job's events through {@code SaveEvents.publish},
 *       keep the events for a test to read, and move the job's version, by {@link
 *       com.dispatchflow.shared.AsSaved#saveInMemory};
 *   <li>{@link #readCapacityUnderLock} reads a lane's queued and started jobs from the kept
 *       instances, as the adapter does under the lane's lock, but lists them in the order they were
 *       added;
 *   <li>{@link #lockOldestQueued} takes a lane's oldest queued job, by the order of the adapter's
 *       query.
 * </ul>
 *
 * <p>Since it keeps the instances, a change a test makes to a job is seen at once, and a save that
 * breaks can't undo the change its caller made: a test of a broken save asserts what the save was
 * asked, not the job's phase after it. A save that loses a race leaves the other transaction's job
 * kept instead.
 */
public final class InMemorySolveJobRepository implements SolveJobRepository {

    private static final String KIND = SolveJob.class.getSimpleName();

    private final Map<JobId, SolveJob> jobs = new LinkedHashMap<>();
    private final Map<JobId, Version> storedVersions = new HashMap<>();
    private final List<DomainEvent> published = new ArrayList<>();
    private @Nullable SolveJob savedFirstByAnother;
    private int savesBeforeABreak = -1;
    private @Nullable RuntimeException breakage;

    /**
     * Returns every job kept.
     *
     * @return the jobs, in the order they were added
     */
    public List<SolveJob> all() {
        return List.copyOf(jobs.values());
    }

    /**
     * Returns every event the saves and adds published, in order.
     *
     * @return the events
     */
    public List<DomainEvent> published() {
        return List.copyOf(published);
    }

    /**
     * Makes the next save of a job lose its race to another transaction that saved {@code theirs},
     * a job with the same ID, first: the save stores {@code theirs} and throws {@code StaleVersion},
     * as the adapter's would after the watchdog's commit.
     *
     * @param theirs the job as the other transaction saved it
     */
    public void loseTheNextSaveTo(SolveJob theirs) {
        this.savedFirstByAnother = theirs;
    }

    /**
     * Lets a number of saves through, then fails the next one with an error, as a database that
     * stopped answering would.
     *
     * @param savesThatWork how many saves still work
     * @param failure what the next one throws
     */
    public void breakTheSaveAfter(int savesThatWork, RuntimeException failure) {
        this.savesBeforeABreak = savesThatWork;
        this.breakage = failure;
    }

    @Override
    public Optional<SolveJob> find(JobId id) {
        return Optional.ofNullable(jobs.get(id));
    }

    @Override
    public void add(SolveJob job) {
        if (job.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a job never saved");
        }
        keep(job);
    }

    @Override
    public void save(SolveJob job) {
        if (savesBeforeABreak == 0 && breakage != null) {
            savesBeforeABreak = -1;
            throw breakage;
        }
        if (savesBeforeABreak > 0) {
            savesBeforeABreak--;
        }
        SolveJob theirs = savedFirstByAnother;
        if (theirs != null && theirs.id().equals(job.id())) {
            savedFirstByAnother = null;
            // Stored as the other transaction's save stored it: saved, its events published, and
            // saved again as any job is later.
            keep(theirs);
            throw new StaleVersion(KIND, job.id().value());
        }
        Version stored = storedVersions.get(job.id());
        if (stored == null) {
            throw new IllegalStateException("save takes a job that was added");
        }
        if (!job.version().equals(stored)) {
            throw new StaleVersion(KIND, job.id().value());
        }
        keep(job);
    }

    private void keep(SolveJob job) {
        published.addAll(SaveEvents.publish(job));
        saveInMemory(job);
        jobs.put(job.id(), job);
        storedVersions.put(job.id(), job.version());
    }

    @Override
    public LaneCapacity readCapacityUnderLock(Lane lane) {
        List<SolveJob> inLane =
                jobs.values().stream().filter(job -> job.lane() == lane).toList();
        List<PlanId> queued = inLane.stream()
                .filter(job -> job.phase() instanceof SolveJob.Phase.Queued)
                .map(SolveJob::plan)
                .toList();
        List<PlanId> started = inLane.stream()
                .filter(job -> job.phase() instanceof SolveJob.Phase.BuildingMatrix
                        || job.phase() instanceof SolveJob.Phase.Running)
                .map(SolveJob::plan)
                .toList();
        return LaneCapacity.readUnderLock(lane, queued, started);
    }

    @Override
    public Optional<SolveJob> lockOldestQueued(Lane lane) {
        return jobs.values().stream()
                .filter(job -> job.lane() == lane)
                .filter(job -> job.phase() instanceof SolveJob.Phase.Queued)
                .min(Comparator.comparing(SolveJob::requestedAt)
                        .thenComparing(job -> job.id().value()));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<JobId> listUnfinished() {
        throw new UnsupportedOperationException("the in-memory jobs don't list unfinished jobs yet");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<JobId> listUnfinishedOn(DeliveryDate date) {
        throw new UnsupportedOperationException("the in-memory jobs don't list a date's unfinished jobs yet");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public int eraseCoordinatesDatedBefore(DeliveryDate cutoff) {
        throw new UnsupportedOperationException("the in-memory jobs keep no coordinates");
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public int erasePositionsReceivedBefore(Instant cutoff) {
        throw new UnsupportedOperationException("the in-memory jobs keep no positions");
    }
}
