package com.dispatchflow.shared.adapter.in.schedule;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends a failed event to its listener again, up to 5 more times, and deletes the records of
 * delivered events after 7 days (ADR-064, ADR-166 decision 9). The records are Spring Modulith's
 * event publication registry: one publication for each event and listener.
 *
 * <p>Modulith 2.1 resubmits nothing on a schedule by itself (Modulith issue #1439), so this job
 * does it:
 *
 * <ul>
 *   <li>every minute it resubmits each failed publication that has been resubmitted fewer than
 *       {@link #MAX_RESUBMISSIONS} times;
 *   <li>every hour it deletes the completed publications older than {@link #RETENTION}.
 * </ul>
 *
 * <p>Modulith's own monitor marks as failed a publication still published, processing or
 * resubmitted after 2 minutes (the staleness limit), so this job takes it up too. A publication
 * with no resubmission left waits for the next restart, where Modulith republishes every incomplete
 * publication not mid-resubmission.
 *
 * <p>It reads every incomplete publication and picks with {@link #RESUBMITTABLE}, rather than
 * {@code FailedEventPublications.resubmit}, which reads only the oldest failed ones before it
 * filters: the publications left past the limit would hold that window, and newer ones would never
 * be resubmitted (Modulith issue #1906).
 *
 * <p>It assumes one core instance, as ADR-064 does: two would resubmit the same publication twice.
 */
@Component
public final class EventPublicationRetries {

    /** How many times a failed publication is resubmitted before it is left alone (ADR-064). */
    static final int MAX_RESUBMISSIONS = 5;

    /** How long a completed publication is kept, to trace an event's delivery (ADR-064). */
    static final Duration RETENTION = Duration.ofDays(7);

    private static final long RESUBMISSION_INTERVAL_MINUTES = 1;
    private static final long PURGE_INTERVAL_HOURS = 1;

    /**
     * A failed publication with a resubmission left. Modulith counts the first delivery as attempt 1
     * and each resubmission as one more, so the attempts past the first are its resubmissions.
     */
    static final Predicate<EventPublication> RESUBMITTABLE = publication ->
            publication.getStatus() == Status.FAILED && publication.getCompletionAttempts() - 1 < MAX_RESUBMISSIONS;

    private final IncompleteEventPublications incomplete;
    private final CompletedEventPublications completed;

    EventPublicationRetries(IncompleteEventPublications incomplete, CompletedEventPublications completed) {
        this.incomplete = incomplete;
        this.completed = completed;
    }

    /**
     * Resubmits each failed publication with a resubmission left. Modulith marks each one
     * resubmitted, which counts the attempt, before it calls the publication's listener again, and
     * logs a listener that can't be found.
     */
    @Scheduled(fixedDelay = RESUBMISSION_INTERVAL_MINUTES, timeUnit = TimeUnit.MINUTES)
    public void resubmitFailed() {
        incomplete.resubmitIncompletePublications(RESUBMITTABLE);
    }

    /** Deletes the completed publications older than {@link #RETENTION}; incomplete ones stay. */
    @Scheduled(fixedDelay = PURGE_INTERVAL_HOURS, timeUnit = TimeUnit.HOURS)
    public void deleteOldCompleted() {
        completed.deletePublicationsOlderThan(RETENTION);
    }
}
