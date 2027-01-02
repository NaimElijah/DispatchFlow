package com.dispatchflow;

import com.dispatchflow.shared.DomainEvent;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.flywaydb.core.api.Location;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.orm.jpa.persistenceunit.ManagedClassNameFilter;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * What the test classpath adds to the persistence setup. {@link TestcontainersConfiguration}
 * imports it, so the integration tests that start the application and {@code just core-run} both
 * load it, and both scan the test classpath's entities.
 *
 * <p>The ArchUnit fixtures under {@code archfixture} carry JPA annotations on purpose, some of them
 * deliberately wrong, and Hibernate would map every one it scans, so it scans none of them. The
 * persistence fixtures it does scan get their tables from {@code db/fixture}, whose migrations are
 * numbered {@code V0_*}, a range no real migration takes (ADR-126).
 *
 * <p>Spring Modulith stores a publication for every listener bound to a commit, and proxies its
 * bean to complete the publication when the listener returns (ADR-166). So the two listeners here
 * are classes Spring can subclass, with public methods, and read through those methods.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestPersistenceConfiguration {

    private static final String ARCHITECTURE_FIXTURES = "com.dispatchflow.archfixture.";
    private static final Location FIXTURE_MIGRATIONS = new Location("classpath:db/fixture");

    @Bean
    ManagedClassNameFilter noArchitectureFixtures() {
        return className -> !className.startsWith(ARCHITECTURE_FIXTURES);
    }

    @Bean
    FlywayConfigurationCustomizer fixtureMigrations() {
        return configuration -> configuration.locations(
                Stream.concat(Stream.of(configuration.getLocations()), Stream.of(FIXTURE_MIGRATIONS))
                        .toArray(Location[]::new));
    }

    @Bean
    Transactions transactions(PlatformTransactionManager manager) {
        return new Transactions(manager);
    }

    @Bean
    RecordedEvents recordedEvents() {
        return new RecordedEvents();
    }

    @Bean
    RegistryProbeListener registryProbeListener() {
        return new RegistryProbeListener();
    }

    @Bean
    StoredPublications storedPublications(JdbcClient jdbc) {
        return new StoredPublications(jdbc);
    }

    /**
     * The domain events the context published, as they were published and once their transaction
     * committed. Its listener bound to the commit is a registry listener like any other (ADR-166):
     * Spring Modulith stores a publication for each committed event and completes it when the
     * listener returns, so a persistence test that commits an event also proves that the event
     * serializes and that {@code app} may write the registry.
     */
    public static class RecordedEvents {

        private final List<DomainEvent> published = new CopyOnWriteArrayList<>();
        private final List<DomainEvent> committed = new CopyOnWriteArrayList<>();

        /**
         * Records an event as it is published.
         *
         * @param event the event
         */
        @EventListener
        public void onPublished(DomainEvent event) {
            published.add(event);
        }

        /**
         * Records an event once its transaction has committed.
         *
         * @param event the event
         */
        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onCommitted(DomainEvent event) {
            committed.add(event);
        }

        /**
         * The events published so far, committed or not.
         *
         * @return a copy, in publication order
         */
        public List<DomainEvent> published() {
            return List.copyOf(published);
        }

        /**
         * The events whose transaction committed.
         *
         * @return a copy, in commit order
         */
        public List<DomainEvent> committed() {
            return List.copyOf(committed);
        }

        /** Forgets every recorded event, so a test sees only its own. */
        public void clear() {
            published.clear();
            committed.clear();
        }
    }

    /**
     * A test-only event that proves the registry (ADR-166). It is no {@link DomainEvent}, so {@link
     * RecordedEvents} doesn't hear it, and its ID lets each test read its own publication alone, so
     * one probe's publication is never completed by another's.
     *
     * @param id the probe's own ID, unique to its test
     */
    public record RegistryProbe(UUID id) {}

    /**
     * A publication's row in the registry's table, as {@code V13} stores it.
     *
     * @param status the publication's state, as Spring Modulith names it
     * @param completionAttempts 1 for the first delivery, and 1 more for each resubmission
     * @param publicationDate when the event's transaction stored it
     * @param completionDate when its listener completed, or null while it hasn't
     */
    public record StoredPublication(
            Status status,
            int completionAttempts,
            Instant publicationDate,
            @Nullable Instant completionDate) {}

    /**
     * Reads publications from {@code events.event_publication}, and moves a probe's times back, as
     * {@code app}, so a test sees the stored state and the grants the migrations give (ADR-166). An
     * event is found by its type and an ID its serialized form carries, such as a probe's own ID or
     * an aggregate's.
     */
    public static final class StoredPublications {

        private static final String PROBE_TYPE = RegistryProbe.class.getName();

        private final JdbcClient jdbc;

        StoredPublications(JdbcClient jdbc) {
            this.jdbc = jdbc;
        }

        /**
         * A probe's publication.
         *
         * @param probe the probe's ID
         * @return its row, or empty when none is stored
         */
        public Optional<StoredPublication> of(UUID probe) {
            return of(RegistryProbe.class, probe);
        }

        /**
         * The one publication of an event of the given type whose serialized form carries an ID.
         *
         * @param eventType the event's class, as the registry stores it
         * @param id an ID only that event carries
         * @return its row, or empty when none is stored
         */
        public Optional<StoredPublication> of(Class<?> eventType, UUID id) {
            return jdbc.sql("""
                            SELECT status, completion_attempts, publication_date, completion_date
                            FROM events.event_publication
                            WHERE event_type = :type AND serialized_event LIKE :probe
                            """)
                    .param("type", eventType.getName())
                    .param("probe", "%" + id + "%")
                    .query((row, number) -> new StoredPublication(
                            Status.valueOf(row.getString("status")),
                            row.getInt("completion_attempts"),
                            row.getObject("publication_date", OffsetDateTime.class)
                                    .toInstant(),
                            Optional.ofNullable(row.getObject("completion_date", OffsetDateTime.class))
                                    .map(OffsetDateTime::toInstant)
                                    .orElse(null)))
                    .optional();
        }

        /**
         * How many deliveries a listener has completed of events whose serialized form carries an ID.
         *
         * @param listenerId the listener's ID, as its annotation names it
         * @param id an ID the events carry, such as their aggregate's
         * @return the count, 0 while none has completed
         */
        public int countCompletedBy(String listenerId, UUID id) {
            return jdbc.sql("""
                            SELECT count(*) FROM events.event_publication
                            WHERE listener_id = :listener AND serialized_event LIKE :id
                              AND completion_date IS NOT NULL
                            """)
                    .param("listener", listenerId)
                    .param("id", "%" + id + "%")
                    .query(Integer.class)
                    .single();
        }

        /**
         * Moves a probe's completion back in time, as if it completed that long before it did. It
         * moves the time the registry wrote, by the JVM's clock, so the purge, which reads that clock
         * too, compares two times from one clock.
         *
         * @param probe the probe's ID
         * @param ago how much earlier it now completed
         * @throws AssertionError when the probe has no completed publication
         */
        public void backdateCompletion(UUID probe, Duration ago) {
            int moved = jdbc.sql("""
                            UPDATE events.event_publication
                            SET completion_date = completion_date - make_interval(secs => :seconds)
                            WHERE event_type = :type AND serialized_event LIKE :probe
                              AND completion_date IS NOT NULL
                            """)
                    .param("seconds", ago.toSeconds())
                    .param("type", PROBE_TYPE)
                    .param("probe", "%" + probe + "%")
                    .update();
            if (moved != 1) {
                throw new AssertionError("probe " + probe + " has no completed publication to backdate");
            }
        }

        /**
         * Moves a probe's publication back in time, as if it was published that long before it was,
         * by the JVM's clock the registry wrote it with.
         *
         * @param probe the probe's ID
         * @param ago how much earlier it was now published
         * @throws AssertionError when the probe has no publication
         */
        public void backdatePublication(UUID probe, Duration ago) {
            int moved = jdbc.sql("""
                            UPDATE events.event_publication
                            SET publication_date = publication_date - make_interval(secs => :seconds)
                            WHERE event_type = :type AND serialized_event LIKE :probe
                            """)
                    .param("seconds", ago.toSeconds())
                    .param("type", PROBE_TYPE)
                    .param("probe", "%" + probe + "%")
                    .update();
            if (moved != 1) {
                throw new AssertionError("probe " + probe + " has no publication to backdate");
            }
        }
    }

    /** The failure {@link RegistryProbeListener} throws when a test asked it to fail. */
    public static final class RegistryProbeRefused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        RegistryProbeRefused(UUID probe) {
            super("the test asked the listener to refuse probe " + probe);
        }
    }

    /**
     * Hears each {@link RegistryProbe} after its transaction commits, on the application executor,
     * as a module's listener adapter does (ADR-129), so the registry stores a publication for it and
     * completes or fails it as the listener returns or throws. A test can make it fail a probe a
     * number of times, and hold a probe's delivery until the test releases it. Each count and each
     * hold belongs to one probe's ID, so a resubmission still running from another test changes
     * nothing here.
     */
    public static class RegistryProbeListener {

        /** How long a held delivery waits for its release before it fails. */
        private static final Duration HOLD_LIMIT = Duration.ofSeconds(30);

        private final Map<UUID, AtomicInteger> failuresLeft = new ConcurrentHashMap<>();
        private final Map<UUID, CountDownLatch> holds = new ConcurrentHashMap<>();
        private final Map<UUID, AtomicInteger> deliveries = new ConcurrentHashMap<>();

        /**
         * Makes the next deliveries of a probe fail.
         *
         * @param probe the probe's ID
         * @param times how many deliveries throw before one succeeds
         */
        public void failNextDeliveries(UUID probe, int times) {
            failuresLeft.put(probe, new AtomicInteger(times));
        }

        /**
         * Holds each delivery of a probe that arrives from now on, until {@link #release} runs.
         *
         * @param probe the probe's ID
         */
        public void hold(UUID probe) {
            holds.put(probe, new CountDownLatch(1));
        }

        /**
         * Lets a held delivery of a probe go on.
         *
         * @param probe the probe's ID
         */
        public void release(UUID probe) {
            CountDownLatch hold = holds.remove(probe);
            if (hold != null) {
                hold.countDown();
            }
        }

        /**
         * How many times a probe reached the listener, failed deliveries included.
         *
         * @param probe the probe's ID
         * @return the count, 0 if it never arrived
         */
        public int countDeliveries(UUID probe) {
            AtomicInteger count = deliveries.get(probe);
            return count == null ? 0 : count.get();
        }

        /**
         * Hears a committed probe.
         *
         * @param probe the probe
         * @throws InterruptedException if a held delivery is interrupted while it waits
         * @throws RegistryProbeRefused when the test asked for this delivery to fail
         * @throws AssertionError when a held delivery is never released
         */
        @Async
        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void on(RegistryProbe probe) throws InterruptedException {
            deliveries.computeIfAbsent(probe.id(), id -> new AtomicInteger()).incrementAndGet();
            CountDownLatch hold = holds.get(probe.id());
            if (hold != null && !hold.await(HOLD_LIMIT.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new AssertionError("probe " + probe.id() + " was held and never released");
            }
            AtomicInteger left = failuresLeft.get(probe.id());
            if (left != null && left.getAndDecrement() > 0) {
                throw new RegistryProbeRefused(probe.id());
            }
        }
    }
}
