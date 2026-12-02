package com.dispatchflow.shared.adapter.in.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.RegistryProbe;
import com.dispatchflow.TestPersistenceConfiguration.RegistryProbeListener;
import com.dispatchflow.TestPersistenceConfiguration.StoredPublication;
import com.dispatchflow.TestPersistenceConfiguration.StoredPublications;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.test.Scenario;

/**
 * The job that keeps ADR-064's retries and retention, against a real PostgreSQL (ADR-166 decision
 * 9). The integration tests run with scheduling off, so each test calls the job as its schedule
 * would, and waits on the stored row, never a fixed time.
 *
 * <p>Each test publishes a {@link RegistryProbe} with its own ID and reads only that probe's row.
 * The job works on every stored publication, so a row another test left may be resubmitted too;
 * the probe listener counts and fails each probe on its own, so that changes no assertion here.
 */
@IntegrationTest
class EventPublicationRetriesIT {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final long KEY_PREFIX = 0x0190a5e2_7c3b_7e02L;
    private static final Duration OLDER_THAN_THE_RETENTION = EventPublicationRetries.RETENTION.plusDays(1);
    private static final Duration WELL_WITHIN_THE_RETENTION = Duration.ofDays(1);
    private static final int ALWAYS = Integer.MAX_VALUE;

    @Autowired
    private EventPublicationRetries retries;

    @Autowired
    private RegistryProbeListener listener;

    @Autowired
    private StoredPublications publications;

    @Test
    void GivenAListenerThatFailedOnce_WhenIncompletePublicationsAreResubmitted_ThenItIsDeliveredAgainAndMarkedComplete(
            Scenario scenario) {
        UUID probe = key(1);
        listener.failTimes(probe, 1);
        failed(scenario, probe, 1);

        scenario.stimulate(retries::resubmitFailed)
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> hasStatus(stored, Status.COMPLETED))
                .andVerify(stored ->
                        assertThat(stored.orElseThrow().completionAttempts()).isEqualTo(2));
        assertThat(listener.deliveries(probe)).isEqualTo(2);
    }

    @Test
    void GivenAListenerThatKeepsFailing_WhenResubmittedPastTheLimit_ThenThePublicationStaysIncomplete(
            Scenario scenario) {
        UUID probe = key(2);
        listener.failTimes(probe, ALWAYS);
        failed(scenario, probe, 1);

        for (int resubmission = 1; resubmission <= EventPublicationRetries.MAX_RESUBMISSIONS; resubmission++) {
            int attempts = 1 + resubmission;
            scenario.stimulate(retries::resubmitFailed)
                    .andWaitAtMost(WAIT)
                    .andWaitForStateChange(() -> publications.of(probe), stored -> isFailedAfter(stored, attempts))
                    .andVerify(stored ->
                            assertThat(stored.orElseThrow().completionDate()).isNull());
        }
        retries.resubmitFailed();

        StoredPublication stored = publications.of(probe).orElseThrow();
        assertThat(stored.status()).isEqualTo(Status.FAILED);
        assertThat(stored.completionAttempts()).isEqualTo(1 + EventPublicationRetries.MAX_RESUBMISSIONS);
        assertThat(listener.deliveries(probe)).isEqualTo(1 + EventPublicationRetries.MAX_RESUBMISSIONS);
    }

    @Test
    void GivenCompletedPublications_WhenThePurgeRuns_ThenOnlyThoseOlderThanSevenDaysAreDeleted(Scenario scenario) {
        UUID old = key(3);
        UUID recent = key(4);
        UUID oldButFailed = key(5);
        completed(scenario, old);
        completed(scenario, recent);
        listener.failTimes(oldButFailed, ALWAYS);
        failed(scenario, oldButFailed, 1);
        publications.backdateCompletion(old, OLDER_THAN_THE_RETENTION);
        publications.backdateCompletion(recent, WELL_WITHIN_THE_RETENTION);
        publications.backdatePublication(oldButFailed, OLDER_THAN_THE_RETENTION);

        retries.purgeCompleted();

        assertThat(publications.of(old)).isEmpty();
        assertThat(publications.of(recent)).isPresent();
        assertThat(publications.of(oldButFailed)).isPresent();
    }

    /** Publishes a probe in a transaction of its own and waits for its listener to complete it. */
    private void completed(Scenario scenario, UUID probe) {
        scenario.publish(new RegistryProbe(probe))
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> hasStatus(stored, Status.COMPLETED))
                .andVerify(stored -> assertThat(stored).isPresent());
    }

    /** Publishes a probe in a transaction of its own and waits for its listener to fail it. */
    private void failed(Scenario scenario, UUID probe, int attempts) {
        scenario.publish(new RegistryProbe(probe))
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> isFailedAfter(stored, attempts))
                .andVerify(stored -> assertThat(stored).isPresent());
    }

    private static boolean hasStatus(Optional<StoredPublication> stored, Status status) {
        return stored.map(publication -> publication.status() == status).orElse(false);
    }

    private static boolean isFailedAfter(Optional<StoredPublication> stored, int attempts) {
        return stored.map(publication ->
                        publication.status() == Status.FAILED && publication.completionAttempts() == attempts)
                .orElse(false);
    }

    private static UUID key(int number) {
        return new UUID(KEY_PREFIX, number);
    }
}
