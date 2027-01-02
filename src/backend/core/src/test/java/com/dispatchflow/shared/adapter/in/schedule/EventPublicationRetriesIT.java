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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.test.Scenario;

/**
 * Tests, against a real PostgreSQL, the job that resubmits failed event publications and deletes
 * old completed ones (ADR-064, ADR-166 decision 9). The integration tests run with scheduling off,
 * so each test calls the job as its schedule would, outside any transaction, and waits on the
 * stored row, never a fixed time.
 *
 * <p>Each test publishes {@link RegistryProbe}s with IDs of its own and reads only their rows.
 * The job works on every stored publication, so a row another test left may be resubmitted too;
 * the probe listener counts and fails each probe on its own, so that changes no assertion here.
 */
@IntegrationTest
class EventPublicationRetriesIT {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final long KEY_PREFIX = 0x0190a5e2_7c3b_7e02L;
    // ADR-064's retention, written out rather than read from the job, so the test pins it. The rows
    // are moved back from the times the registry wrote, so a minute either side is wider than the
    // test's own run between the completion and the purge.
    private static final Duration SEVEN_DAYS = Duration.ofDays(7);
    private static final Duration JUST_PAST_THE_RETENTION = SEVEN_DAYS.plusMinutes(1);
    private static final Duration JUST_WITHIN_THE_RETENTION = SEVEN_DAYS.minusMinutes(1);
    /** Spring Modulith's default resubmission batch, the window {@code FailedEventPublications} reads. */
    private static final int MODULITH_DEFAULT_BATCH = 100;

    private static final int ALWAYS = Integer.MAX_VALUE;

    @Autowired
    private EventPublicationRetries retries;

    @Autowired
    private RegistryProbeListener listener;

    @Autowired
    private StoredPublications publications;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenAListenerThatFailedOnce_WhenIncompletePublicationsAreResubmitted_ThenItIsDeliveredAgainAndMarkedComplete(
            Scenario scenario) {
        UUID probe = key(1);
        listener.failNextDeliveries(probe, 1);
        publishAndAwaitFailure(scenario, probe, 1);

        scenario.stimulate((tx, events) -> {
                    retries.resubmitFailed();
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> hasStatus(stored, Status.COMPLETED))
                .andVerify(stored ->
                        assertThat(stored.orElseThrow().completionAttempts()).isEqualTo(2));
        assertThat(listener.countDeliveries(probe)).isEqualTo(2);
    }

    @Test
    void GivenAListenerThatKeepsFailing_WhenResubmittedPastTheLimit_ThenThePublicationStaysIncomplete(
            Scenario scenario) {
        UUID probe = key(2);
        listener.failNextDeliveries(probe, ALWAYS);
        publishAndAwaitFailure(scenario, probe, 1);

        for (int resubmission = 1; resubmission <= EventPublicationRetries.MAX_RESUBMISSIONS; resubmission++) {
            int attempts = 1 + resubmission;
            scenario.stimulate((tx, events) -> {
                        retries.resubmitFailed();
                    })
                    .andWaitAtMost(WAIT)
                    .andWaitForStateChange(() -> publications.of(probe), stored -> isFailedAfter(stored, attempts))
                    .andVerify(stored ->
                            assertThat(stored.orElseThrow().completionDate()).isNull());
        }
        retries.resubmitFailed();

        StoredPublication stored = publications.of(probe).orElseThrow();
        assertThat(stored.status()).isEqualTo(Status.FAILED);
        assertThat(stored.completionAttempts()).isEqualTo(1 + EventPublicationRetries.MAX_RESUBMISSIONS);
        assertThat(listener.countDeliveries(probe)).isEqualTo(1 + EventPublicationRetries.MAX_RESUBMISSIONS);
    }

    @Test
    void GivenCompletedPublications_WhenThePurgeRuns_ThenOnlyThoseOlderThanSevenDaysAreDeleted(Scenario scenario) {
        UUID old = key(3);
        UUID recent = key(4);
        UUID oldButFailed = key(5);
        publishAndAwaitCompletion(scenario, old);
        publishAndAwaitCompletion(scenario, recent);
        listener.failNextDeliveries(oldButFailed, ALWAYS);
        publishAndAwaitFailure(scenario, oldButFailed, 1);
        publications.backdateCompletion(old, JUST_PAST_THE_RETENTION);
        publications.backdateCompletion(recent, JUST_WITHIN_THE_RETENTION);
        publications.backdatePublication(oldButFailed, JUST_PAST_THE_RETENTION);

        retries.deleteOldCompleted();

        assertThat(publications.of(old)).isEmpty();
        assertThat(publications.of(recent)).isPresent();
        assertThat(publications.of(oldButFailed)).isPresent();
    }

    /**
     * The reason the job filters every incomplete publication rather than using Modulith's batched
     * {@code FailedEventPublications.resubmit}, which reads the oldest failed rows first and filters
     * after (Modulith issue #1906): a batch of publications past the limit, all older, must not keep a
     * newer failed one from being resubmitted. The old rows are written straight into the table.
     */
    @Test
    void GivenAFullBatchOfPublicationsPastTheLimit_WhenTheJobResubmits_ThenANewerFailedOneIsStillDelivered(
            Scenario scenario) {
        jdbc.sql("""
                        INSERT INTO events.event_publication
                            (id, listener_id, event_type, serialized_event, publication_date, status,
                             completion_attempts)
                        SELECT ('0190a5e2-7c3b-7e03-8000-' || lpad(n::text, 12, '0'))::uuid,
                               'a listener no longer there', :type,
                               '{"id":"0190a5e2-7c3b-7e03-8000-' || lpad(n::text, 12, '0') || '"}',
                               now() - interval '1 day', 'FAILED', :attempts
                        FROM generate_series(1, :rows) AS n
                        """)
                .param("type", RegistryProbe.class.getName())
                .param("attempts", 1 + EventPublicationRetries.MAX_RESUBMISSIONS)
                .param("rows", MODULITH_DEFAULT_BATCH)
                .update();
        UUID probe = key(6);
        listener.failNextDeliveries(probe, 1);
        publishAndAwaitFailure(scenario, probe, 1);

        scenario.stimulate((tx, events) -> {
                    retries.resubmitFailed();
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> hasStatus(stored, Status.COMPLETED))
                .andVerify(stored ->
                        assertThat(stored.orElseThrow().completionAttempts()).isEqualTo(2));
    }

    /** Publishes a probe in a transaction of its own and waits for its listener to complete it. */
    private void publishAndAwaitCompletion(Scenario scenario, UUID probe) {
        scenario.publish(new RegistryProbe(probe))
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), stored -> hasStatus(stored, Status.COMPLETED))
                .andVerify(stored -> assertThat(stored).isPresent());
    }

    /** Publishes a probe in a transaction of its own and waits for its listener to fail it. */
    private void publishAndAwaitFailure(Scenario scenario, UUID probe, int attempts) {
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
