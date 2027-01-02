package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PessimisticLockException;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class DispatchFlowApplicationIT {

    /** PostgreSQL's SQL state for a statement its lock timeout cancelled. */
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    /** Takes an advisory lock for the transaction, under a key no module uses. */
    private static final String TAKE_THE_TEST_LOCK =
            "SELECT 1 FROM pg_advisory_xact_lock(hashtext('test:lock-timeout'))";

    /** What a transaction's connection reports: its backend, its level, and whether it is read-only. */
    private static final String THE_TRANSACTIONS_CONNECTION = """
            SELECT pg_catalog.pg_backend_pid() AS backend,
                   pg_catalog.current_setting('transaction_isolation') AS level,
                   pg_catalog.current_setting('transaction_read_only') AS read_only
            """;

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Transactions transactions;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private HikariDataSource pool;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private LoggingSystem loggingSystem;

    @Autowired
    private ApplicationContext context;

    /** A scheduled job would run against the shared test database at any moment (ADR-140). */
    @Test
    void GivenTheIntegrationTestProperties_WhenTheContextStarts_ThenSchedulingIsOff() {
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME))
                .isFalse();
        assertThat(context.containsBean(TaskManagementConfigUtils.ASYNC_ANNOTATION_PROCESSOR_BEAN_NAME))
                .isTrue();
    }

    @Test
    void GivenAPostgresDatabase_WhenHealthIsProbed_ThenUp() {
        MvcTestResult health = mvc.get().uri("/actuator/health").exchange();

        assertThat(health).hasStatusOk();
        assertThat(health).bodyJson().extractingPath("$.status").asString().isEqualTo("UP");
    }

    /**
     * These loggers can quote personal data, so each has a level of its own. Below INFO, some at
     * DEBUG and others only at TRACE, they write SQL, bind values, values read, the server's error
     * detail, Spring MVC's exceptions and bodies whole (NFR-19, ADR-170), or what a request carries
     * to Tomcat, such as every whole cookie header (ADR-171). The explicit level keeps them quiet
     * when the root level, or Boot's {@code trace=true}, is raised.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "org.postgresql",
                "org.hibernate.SQL",
                "org.hibernate.orm.jdbc.bind",
                "org.hibernate.orm.jdbc.extract",
                "org.springframework.web",
                "org.apache.tomcat",
                "org.apache.catalina",
                "org.apache.coyote"
            })
    void GivenALoggerThatCanQuotePersonalData_WhenItsLevelIsRead_ThenItIsSetToInfoOfItsOwn(String logger) {
        assertThat(loggingSystem.getLoggerConfiguration(logger).getConfiguredLevel())
                .isEqualTo(LogLevel.INFO);
    }

    /**
     * These Spring loggers write a refused request's details at WARN (NFR-19, ADR-170, ADR-171):
     * the client's method for a 405; the whole of an exception that Spring's default resolver
     * answers, which happens only once the contract's handler has failed, itself a failure that
     * Spring logs at WARN; and a path that the handler of static files refuses or can't place.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "org.springframework.web.servlet.PageNotFound",
                "org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver",
                "org.springframework.web.servlet.resource"
            })
    void GivenASpringLoggerThatQuotesARefusedRequest_WhenItsLevelIsRead_ThenItIsSetToErrorOfItsOwn(String logger) {
        assertThat(loggingSystem.getLoggerConfiguration(logger).getConfiguredLevel())
                .isEqualTo(LogLevel.ERROR);
    }

    /**
     * Tomcat writes these lines at INFO before any filter runs: the raw target, a malformed header line
     * or the invalid Host of a request it can't parse, and the name and value of a cookie it can't. {@code WebOverTomcatIT} shows neither line
     * is written; this shows the level that keeps each one off is set (NFR-19, ADR-171).
     */
    @ParameterizedTest
    @ValueSource(strings = {"org.apache.coyote.http11.Http11Processor", "org.apache.tomcat.util.http.parser.Cookie"})
    void GivenATomcatLoggerThatQuotesTheRawRequest_WhenItsLevelIsRead_ThenItIsSetToWarnOfItsOwn(String logger) {
        assertThat(loggingSystem.getLoggerConfiguration(logger).getConfiguredLevel())
                .isEqualTo(LogLevel.WARN);
    }

    /**
     * The driver opens each session in the JVM's zone, which the build pins to {@code
     * Asia/Jerusalem}, so without the core's own setting the session would run in that zone.
     */
    @Test
    void GivenTheCoresDatabase_WhenItsSessionIsAskedItsZone_ThenUtc() {
        assertThat(jdbc.sql("SHOW TimeZone").query(String.class).single()).isEqualTo("UTC");
    }

    /** PostgreSQL's own default is 0, which means a wait for a lock has no limit (ADR-136). */
    @Test
    void GivenTheCoresDatabase_WhenItsSessionIsAskedItsLockTimeout_ThenTwoSeconds() {
        assertThat(jdbc.sql("SHOW lock_timeout").query(String.class).single()).isEqualTo("2s");
    }

    /**
     * The tests' init script ran, so the isolation test below meets a database whose default
     * differs from the pin; a moved or renamed script would otherwise leave it passing for nothing.
     */
    @Test
    void GivenTheTestsDatabase_WhenItsOwnSettingsAreRead_ThenItDefaultsToRepeatableRead() {
        String settings = jdbc.sql("""
                        SELECT pg_catalog.array_to_string(s.setconfig, ',')
                        FROM pg_catalog.pg_db_role_setting s
                        JOIN pg_catalog.pg_database d ON d.oid = s.setdatabase
                        WHERE d.datname = pg_catalog.current_database() AND s.setrole = 0
                        """).query(String.class).single();

        assertThat(settings).contains("default_transaction_isolation=repeatable read");
    }

    /**
     * An advisory lock and the read after it, such as a lane's capacity, see what the lock's last
     * holder committed only when each statement takes a fresh snapshot: under {@code REPEATABLE
     * READ} the count would be stale, and a sixth daily job would queue (BR-112, ADR-162). The
     * tests' database defaults to {@code REPEATABLE READ} ({@code TestcontainersConfiguration}), so
     * only the login's own startup option keeps the session at {@code READ COMMITTED}: it outranks
     * every role, database and file setting, which a later {@code ALTER} could change. The test takes
     * a connection the pool has just opened: a {@code REPEATABLE READ} transaction leaves its level on
     * its connection as a session setting, which {@code source} would then report (ADR-178 decision
     * 8, ADR-179).
     */
    @Test
    void GivenADatabaseThatDefaultsToRepeatableRead_WhenTheCoresPoolOpensATransaction_ThenReadCommittedFromTheLogin() {
        pool.getHikariPoolMXBean().softEvictConnections();
        Map<String, Object> isolation =
                transactions.inTransaction(() -> jdbc.sql("""
                        SELECT pg_catalog.current_setting('transaction_isolation') AS level, s.source
                        FROM pg_catalog.pg_settings s WHERE s.name = 'default_transaction_isolation'
                        """).query().singleRow());

        assertThat(isolation).containsEntry("level", "read committed").containsEntry("source", "client");
    }

    /**
     * A read-only transaction at {@code REPEATABLE READ} sets that level on its pooled connection for
     * the session. When it ends, Spring sets {@code READ COMMITTED} back, and Hikari does where Spring
     * could not, so the next transaction on that connection takes its lock and reads at {@code READ
     * COMMITTED}, as "lock, then read" needs (ADR-162, ADR-178 decision 8, ADR-179). The pool hands a
     * thread its last connection first, and the backend's ID shows that it did.
     */
    @Test
    void
            GivenAReadOnlyTransactionAtRepeatableReadThatCommits_WhenTheNextTransactionTakesItsConnection_ThenItReadsAtReadCommitted() {
        AtomicReference<Map<String, Object>> inside = new AtomicReference<>();
        repeatableReadTransaction()
                .executeWithoutResult(status ->
                        inside.set(jdbc.sql(THE_TRANSACTIONS_CONNECTION).query().singleRow()));

        assertTheNextTransactionReadsAtReadCommittedOnTheConnectionOf(inside.get());
    }

    @Test
    void
            GivenAReadOnlyTransactionAtRepeatableReadThatThrows_WhenTheNextTransactionTakesItsConnection_ThenItReadsAtReadCommitted() {
        AtomicReference<Map<String, Object>> inside = new AtomicReference<>();
        assertThatThrownBy(() -> repeatableReadTransaction().executeWithoutResult(status -> {
                    inside.set(jdbc.sql(THE_TRANSACTIONS_CONNECTION).query().singleRow());
                    throw new IllegalStateException("a view's read failed");
                }))
                .isInstanceOf(IllegalStateException.class);

        assertTheNextTransactionReadsAtReadCommittedOnTheConnectionOf(inside.get());
    }

    /** A read-only transaction that reads one copy of the data, as a view's does. */
    private TransactionTemplate repeatableReadTransaction() {
        TransactionTemplate oneCopy = new TransactionTemplate(transactionManager);
        oneCopy.setReadOnly(true);
        oneCopy.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return oneCopy;
    }

    private void assertTheNextTransactionReadsAtReadCommittedOnTheConnectionOf(Map<String, Object> inside) {
        Map<String, Object> next = transactions.inTransaction(
                () -> jdbc.sql(THE_TRANSACTIONS_CONNECTION).query().singleRow());

        assertThat(inside).containsEntry("level", "repeatable read").containsEntry("read_only", "on");
        assertThat(next)
                .containsEntry("backend", inside.get("backend"))
                .containsEntry("level", "read committed")
                .containsEntry("read_only", "off");
    }

    /**
     * A native query through the entity manager ends with JPA's {@code PessimisticLockException}; a
     * Spring Data query's ends with Spring's {@code PessimisticLockingFailureException}, which the
     * persistence tests show (ADR-136). The waiting
     * transaction's statement timeout is longer than the lock timeout, so it ends the wait only if
     * the core's setting is missing, and with another SQL state, which fails the test instead of
     * hanging it.
     */
    @Test
    void GivenAnotherTransactionHoldsALock_WhenTheEntityManagerWaitsForIt_ThenTheWaitEndsAsLockNotAvailable() {
        transactions.inTransaction(() -> {
            jdbc.sql(TAKE_THE_TEST_LOCK).query(Integer.class).single();
            assertThatThrownBy(() -> transactions.inANewTransaction(() -> {
                        jdbc.sql("SET LOCAL statement_timeout = '10s'").update();
                        entityManager.createNativeQuery(TAKE_THE_TEST_LOCK).getSingleResult();
                    }))
                    .isInstanceOf(PessimisticLockException.class)
                    .rootCause()
                    .isInstanceOfSatisfying(
                            SQLException.class,
                            cause -> assertThat(cause.getSQLState()).isEqualTo(LOCK_NOT_AVAILABLE));
        });
    }
}
