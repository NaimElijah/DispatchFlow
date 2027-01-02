package com.dispatchflow.shared.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.dispatchflow.shared.adapter.out.persistence.Ledger.LedgerOpened;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.test.Scenario;

/**
 * Spring Modulith's JDBC event publication registry against a real PostgreSQL (ADR-064, ADR-166):
 * a publication is stored in the transaction of the change that publishes it, so it commits and
 * rolls back with a JPA change, and it stays incomplete until its listener returns. That is the
 * check ADR-126's alternatives name for the JDBC registry beside JPA. It also proves the registry's
 * table comes from Flyway's {@code V13}, matches the schema Modulith ships, refuses an event type
 * outside the core, and that the registry's settings are ADR-064's.
 *
 * <p>A test that publishes an event gives it an ID of its own, and reads only that event's row, so
 * the rows the other tests leave don't matter.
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

    /** The PostgreSQL schema the Spring Modulith 2.1.3 JDBC starter ships, the one V13 copies. */
    private static final String BUNDLED_SCHEMA =
            "org/springframework/modulith/events/jdbc/schemas/v2/schema-postgresql.sql";

    /** A throwaway schema the bundled script is run in, and dropped, for the comparison. */
    private static final String REFERENCE_SCHEMA = "modulith_reference";
    /** V13's one constraint beyond Modulith's schema, which the comparison leaves out. */
    private static final String OUR_CHECK = "event_publication_event_type_ours";

    /**
     * That constraint as PostgreSQL writes it back. It decides which classes the registry may build
     * from a stored row, so the test pins it rather than leaving it to the comparison it is left out
     * of.
     */
    private static final String OUR_CHECK_DEFINITION = "CHECK ((event_type ~~ 'com.dispatchflow.%'::text))";

    /** The logger of the interceptor that logs a failing listener's exception message. */
    private static final String COMPLETION_LOGGER =
            "org.springframework.modulith.events.support.CompletionRegisteringAdvisor$CompletionRegisteringMethodInterceptor";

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
    @DatabaseOwner
    private DataSource ownerDataSource;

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

        scenario.stimulate((tx, events) -> {
                    openLedgerAndPublish(ledger, probe);
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), Optional::isPresent)
                .andVerify(stored -> assertThat(stored).get().satisfies(publication -> {
                    assertThat(publication.status()).isIn(Status.PUBLISHED, Status.PROCESSING);
                    assertThat(publication.completionDate()).isNull();
                }));
        assertThat(isLedgerStored(ledger)).isTrue();

        scenario.stimulate((tx, events) -> {
                    listener.release(probe);
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(() -> publications.of(probe), EventPublicationRegistryIT::isCompleted)
                .andVerify(stored -> assertThat(stored).get().satisfies(publication -> {
                    assertThat(publication.completionAttempts()).isEqualTo(1);
                    assertThat(publication.completionDate()).isNotNull();
                }));
        assertThat(listener.countDeliveries(probe)).isEqualTo(1);
    }

    @Test
    void GivenAnEventPublishedInATransaction_WhenItRollsBack_ThenNoPublicationIsStored() {
        UUID probe = key(2);
        UUID ledger = key(102);

        transactions.inRolledBackTransaction(() -> openLedgerAndPublish(ledger, probe));

        assertThat(publications.of(probe)).isEmpty();
        assertThat(isLedgerStored(ledger)).isFalse();
    }

    /**
     * {@code RecordedEvents} hears every domain event on the thread that committed it, so its
     * publication completes in a transaction of its own, which Modulith opens after the first one
     * has committed.
     */
    @Test
    void GivenADomainEventSavedWithItsAggregate_WhenItsTransactionCommits_ThenItsPublicationIsCompleted(
            Scenario scenario) {
        UUID ledger = key(103);

        scenario.stimulate((tx, events) -> {
                    transactions.inTransaction(() -> {
                        versionedSave.save(Ledger.open(ledger, "Ledger", DATE, MORNING, DEPOT, NOW), ledgers::save);
                    });
                })
                .andWaitAtMost(WAIT)
                .andWaitForStateChange(
                        () -> publications.of(LedgerOpened.class, ledger), EventPublicationRegistryIT::isCompleted)
                .andVerify(stored ->
                        assertThat(stored.orElseThrow().completionDate()).isNotNull());
    }

    @Test
    void GivenTheCoreStartsWithSchemaInitializationOff_WhenTheContextLoads_ThenTheRegistryTableComesFromFlyway() {
        // app may not read Flyway's history; the owner, who runs the migrations, does.
        Boolean migrated = owner.sql("""
                        SELECT success FROM public.flyway_schema_history
                        WHERE script = 'V13__event_publication.sql'
                        """).query(Boolean.class).single();

        assertThat(migrated).isTrue();
        assertThat(environment.getProperty("spring.modulith.events.jdbc.schema-initialization.enabled"))
                .isEqualTo("false");
    }

    /**
     * V13 copies the schema the pinned Modulith starter ships, so a Modulith version whose schema
     * changed fails here and needs a migration of its own. The bundled script runs in a throwaway
     * schema, and its table's columns with their defaults, its constraints and its indexes are
     * compared with V13's, V13's own CHECK aside.
     */
    @Test
    void GivenModulithsBundledSchema_WhenComparedWithV13_ThenTheirColumnsChecksAndIndexesAgree()
            throws IOException, SQLException {
        String bundled = new ClassPathResource(BUNDLED_SCHEMA).getContentAsString(StandardCharsets.UTF_8);
        List<String> reference;
        try (Connection connection = ownerDataSource.getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + REFERENCE_SCHEMA);
            try {
                statement.execute("SET search_path TO " + REFERENCE_SCHEMA);
                for (String ddl : bundled.split(";")) {
                    if (!ddl.isBlank()) {
                        statement.execute(ddl);
                    }
                }
                reference = shapeOf(connection, REFERENCE_SCHEMA);
            } finally {
                statement.execute("RESET search_path");
                statement.execute("DROP SCHEMA " + REFERENCE_SCHEMA + " CASCADE");
            }
        }

        assertThat(shapeOfTheRegistry()).isNotEmpty().isEqualTo(reference);
        assertThat(definitionOfOurCheck()).isEqualTo(OUR_CHECK_DEFINITION);
    }

    @Test
    void GivenAnEventTypeOutsideTheCore_WhenAPublicationNamingItIsInserted_ThenTheTableRefusesIt() {
        assertThatThrownBy(() -> jdbc.sql("""
                                INSERT INTO events.event_publication
                                    (id, listener_id, event_type, serialized_event, publication_date, status,
                                     completion_attempts)
                                VALUES (:id, 'a listener', 'java.lang.Object', '{}', now(), 'FAILED', 1)
                                """).param("id", key(104)).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .hasMessageContaining(OUR_CHECK);
    }

    @Test
    void GivenTheRegistrySettings_WhenTheContextLoads_ThenTheyAreAdr064s() {
        assertThat(List.of(Status.PUBLISHED, Status.PROCESSING, Status.RESUBMITTED))
                .allSatisfy(status -> assertThat(staleness.getStaleness(status)).isEqualTo(STALENESS));
        // Modulith reads the restart flag from the environment itself, when its singletons are made.
        assertThat(environment.getProperty("spring.modulith.events.republish-outstanding-events-on-restart"))
                .isEqualTo("true");
        assertThat(LoggerFactory.getLogger(COMPLETION_LOGGER).isInfoEnabled())
                .as("Modulith's duplicate of a failing listener's line is off")
                .isFalse();
    }

    private void openLedgerAndPublish(UUID ledger, UUID probe) {
        transactions.inTransaction(() -> {
            versionedSave.save(Ledger.open(ledger, "Ledger", DATE, MORNING, DEPOT, NOW), ledgers::save);
            publisher.publishEvent(new RegistryProbe(probe));
        });
    }

    private boolean isLedgerStored(UUID ledger) {
        return jdbc.sql("SELECT count(*) FROM persistence_fixture.ledger WHERE id = ?")
                        .param(ledger)
                        .query(Long.class)
                        .single()
                > 0;
    }

    /** V13's own CHECK, as PostgreSQL writes it back. */
    private String definitionOfOurCheck() throws SQLException {
        try (Connection connection = ownerDataSource.getConnection();
                PreparedStatement check = connection.prepareStatement(
                        "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = ?")) {
            check.setString(1, OUR_CHECK);
            try (ResultSet rows = check.executeQuery()) {
                return rows.next() ? rows.getString(1) : "no such constraint";
            }
        }
    }

    /** The registry table's columns, constraints and indexes in the schema V13 made. */
    private List<String> shapeOfTheRegistry() throws SQLException {
        try (Connection connection = ownerDataSource.getConnection()) {
            return shapeOf(connection, "events");
        }
    }

    /**
     * A table's shape, schema-free: each column's name, type, precision, length, collation,
     * nullability and default in order, each constraint but V13's own CHECK and the NOT NULLs the
     * columns already show, by its name and definition, then each index's definition with the
     * schema's name taken out.
     */
    private static List<String> shapeOf(Connection connection, String schema) throws SQLException {
        List<String> shape = new ArrayList<>();
        try (PreparedStatement columns = connection.prepareStatement("""
                SELECT column_name, data_type, datetime_precision, character_maximum_length, collation_name,
                    is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'event_publication'
                ORDER BY ordinal_position
                """)) {
            columns.setString(1, schema);
            try (ResultSet rows = columns.executeQuery()) {
                while (rows.next()) {
                    List<String> column = new ArrayList<>();
                    for (int index = 1; index <= rows.getMetaData().getColumnCount(); index++) {
                        column.add(rows.getString(index));
                    }
                    shape.add(String.join(" ", column));
                }
            }
        }
        try (PreparedStatement checks = connection.prepareStatement("""
                SELECT c.conname, pg_get_constraintdef(c.oid) FROM pg_constraint c
                JOIN pg_class t ON t.oid = c.conrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.nspname = ? AND t.relname = 'event_publication' AND c.contype <> 'n'
                  AND c.conname <> ?
                ORDER BY c.conname
                """)) {
            checks.setString(1, schema);
            checks.setString(2, OUR_CHECK);
            try (ResultSet rows = checks.executeQuery()) {
                while (rows.next()) {
                    shape.add(rows.getString(1) + " " + rows.getString(2));
                }
            }
        }
        try (PreparedStatement indexes = connection.prepareStatement("""
                SELECT indexdef FROM pg_indexes
                WHERE schemaname = ? AND tablename = 'event_publication'
                ORDER BY indexname
                """)) {
            indexes.setString(1, schema);
            try (ResultSet rows = indexes.executeQuery()) {
                while (rows.next()) {
                    shape.add(rows.getString(1).replace(" " + schema + ".", " "));
                }
            }
        }
        return shape;
    }

    private static boolean isCompleted(Optional<StoredPublication> stored) {
        return stored.map(publication -> publication.status() == Status.COMPLETED)
                .orElse(false);
    }

    private static UUID key(int number) {
        return new UUID(KEY_PREFIX, number);
    }
}
