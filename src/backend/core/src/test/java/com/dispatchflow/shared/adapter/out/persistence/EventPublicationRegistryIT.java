package com.dispatchflow.shared.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.TestPersistenceConfiguration.RegistryProbe;
import com.dispatchflow.TestPersistenceConfiguration.RegistryProbeListener;
import com.dispatchflow.TestPersistenceConfiguration.StoredPublication;
import com.dispatchflow.TestPersistenceConfiguration.StoredPublications;
import com.dispatchflow.Transactions;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.TimeWindow;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.test.Scenario;

/**
 * Spring Modulith's JDBC event publication registry against a real PostgreSQL (ADR-064, ADR-166):
 * a publication is stored in the transaction of the change that publishes it, so it commits and
 * rolls back with a JPA change, and it stays incomplete until its listener returns. That is the
 * check ADR-126's alternatives name for the JDBC registry beside JPA. It also proves the registry's
 * table comes from Flyway's {@code V13} and that its settings are ADR-064's.
 *
 * <p>Each test publishes a {@link RegistryProbe} with its own ID, and reads only that probe's row,
 * so the rows the other tests leave don't matter.
 */
@IntegrationTest
class EventPublicationRegistryIT {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final Duration STALENESS = Duration.ofMinutes(2);
    private static final long KEY_PREFIX = 0x0190a5e2_7c3b_7e01L;
    private static final Instant NOW = Instant.parse("2027-07-13T05:00:00Z");
    private static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2027, 7, 13));
    private static final TimeWindow MORNING = TimeWindow.on(DATE, LocalTime.of(8, 0), LocalTime.of(12, 0));
    private static final GeoPoint DEPOT = GeoPoint.of(32.08, 34.78);

    @Autowired
    private Ledgers ledgers;

    @Autowired
    private VersionedSave versionedSave;

    @Autowired
    private Transactions transactions;

    @Autowired
    private ApplicationEventPublisher publisher;

    @Autowired
    private RegistryProbeListener listener;

    @Autowired
    private StoredPublications publications;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private Environment environment;

    @Autowired
    private StalenessProperties staleness;

    @Test
    void GivenAnEventPublishedInATransaction_WhenItCommits_ThenOnePublicationIsStoredUntilItsListenerCompletes(
            Scenario scenario) {
        UUID probe = key(1);
        UUID ledger = key(101);
        listener.hold(probe);

        scenario.stimulate(() -> openLedgerAndPublish(ledger, probe))
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), Optional::isPresent)
                .andVerify(stored -> assertThat(stored).get().satisfies(publication -> {
                    assertThat(publication.status()).isIn(Status.PUBLISHED, Status.PROCESSING);
                    assertThat(publication.completionDate()).isNull();
                }));
        assertThat(ledgerStored(ledger)).isTrue();

        scenario.stimulate(() -> listener.release(probe))
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), EventPublicationRegistryIT::isCompleted)
                .andVerify(stored -> assertThat(stored).get().satisfies(publication -> {
                    assertThat(publication.completionAttempts()).isEqualTo(1);
                    assertThat(publication.completionDate()).isNotNull();
                }));
        assertThat(listener.deliveries(probe)).isEqualTo(1);
    }

    @Test
    void GivenAnEventPublishedInATransaction_WhenItRollsBack_ThenNoPublicationIsStored() {
        UUID probe = key(2);
        UUID ledger = key(102);

        transactions.inRolledBackTransaction(() -> openLedgerAndPublish(ledger, probe));

        assertThat(publications.of(probe)).isEmpty();
        assertThat(ledgerStored(ledger)).isFalse();
        assertThat(listener.deliveries(probe)).isZero();
    }

    @Test
    void GivenTheCoreStartsWithSchemaInitializationOff_WhenTheContextLoads_ThenTheRegistryTableComesFromFlyway() {
        List<String> columns = jdbc.sql("""
                        SELECT column_name FROM information_schema.columns
                        WHERE table_schema = 'events' AND table_name = 'event_publication'
                        ORDER BY ordinal_position
                        """).query(String.class).list();
        // app may not read Flyway's history; the owner, who runs the migrations, does.
        Boolean migrated = owner.sql("""
                        SELECT success FROM public.flyway_schema_history
                        WHERE script = 'V13__event_publication.sql'
                        """).query(Boolean.class).single();

        assertThat(columns)
                .containsExactly(
                        "id",
                        "listener_id",
                        "event_type",
                        "serialized_event",
                        "publication_date",
                        "completion_date",
                        "status",
                        "completion_attempts",
                        "last_resubmission_date");
        assertThat(migrated).isTrue();
        assertThat(environment.getProperty("spring.modulith.events.jdbc.schema-initialization.enabled"))
                .isEqualTo("false");
        assertThat(environment.getProperty("spring.modulith.events.jdbc.schema"))
                .isEqualTo("events");
        assertThat(environment.getProperty("spring.modulith.events.republish-outstanding-events-on-restart"))
                .isEqualTo("true");
        assertThat(environment.getProperty("spring.modulith.events.completion-mode"))
                .isEqualTo("update");
        assertThat(List.of(Status.PUBLISHED, Status.PROCESSING, Status.RESUBMITTED))
                .allSatisfy(status -> assertThat(staleness.getStaleness(status)).isEqualTo(STALENESS));
    }

    private void openLedgerAndPublish(UUID ledger, UUID probe) {
        transactions.inTransaction(() -> {
            versionedSave.save(Ledger.open(ledger, "Ledger", DATE, MORNING, DEPOT, NOW), ledgers::save);
            publisher.publishEvent(new RegistryProbe(probe));
        });
    }

    private boolean ledgerStored(UUID ledger) {
        return jdbc.sql("SELECT count(*) FROM persistence_fixture.ledger WHERE id = ?")
                        .param(ledger)
                        .query(Long.class)
                        .single()
                > 0;
    }

    private static boolean isCompleted(Optional<StoredPublication> stored) {
        return stored.map(publication -> publication.status() == Status.COMPLETED)
                .orElse(false);
    }

    private static UUID key(int number) {
        return new UUID(KEY_PREFIX, number);
    }
}
