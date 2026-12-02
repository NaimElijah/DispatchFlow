package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PessimisticLockException;
import java.sql.SQLException;
import java.util.Map;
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

@IntegrationTest
class DispatchFlowApplicationIT {

    /** PostgreSQL's SQL state for a statement its lock timeout cancelled. */
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    /** Takes an advisory lock for the transaction, under a key no module uses. */
    private static final String TAKE_THE_TEST_LOCK =
            "SELECT 1 FROM pg_advisory_xact_lock(hashtext('test:lock-timeout'))";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Transactions transactions;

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
     * These loggers write SQL, bind values, values read or the server's error detail, all of which
     * hold personal data, at DEBUG Spring MVC's exceptions and bodies whole (NFR-19, ADR-170), or below
     * INFO what a request carries to Tomcat, such as every whole cookie header (ADR-171). An explicit
     * level keeps them quiet when the root level, or Boot's {@code trace=true}, is raised.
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
     * These Spring loggers write a refused request's details at WARN: the client's method for a 405,
     * an exception Spring's default resolver answers whole, which it does only once the contract's
     * handler has failed, a failure Spring logs at WARN itself (NFR-19, ADR-170), and a path the
     * handler of static files refuses or can't place (ADR-171).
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
     * An advisory lock and the read after it, such as a lane's capacity, see what the lock's last
     * holder committed only when each statement takes a fresh snapshot: under {@code REPEATABLE
     * READ} the count would be stale, and a sixth daily job would queue (BR-112, ADR-162). The
     * tests' database defaults to {@code REPEATABLE READ} ({@code TestcontainersConfiguration}), so
     * only the login's own startup option keeps the session at {@code READ COMMITTED}: it outranks
     * every role, database and file setting, which a later {@code ALTER} could change.
     */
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

    @Test
    void GivenADatabaseThatDefaultsToRepeatableRead_WhenTheCoresPoolOpensATransaction_ThenReadCommittedFromTheLogin() {
        Map<String, Object> isolation =
                transactions.inTransaction(() -> jdbc.sql("""
                        SELECT pg_catalog.current_setting('transaction_isolation') AS level, s.source
                        FROM pg_catalog.pg_settings s WHERE s.name = 'default_transaction_isolation'
                        """).query().singleRow());

        assertThat(isolation).containsEntry("level", "read committed").containsEntry("source", "client");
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
