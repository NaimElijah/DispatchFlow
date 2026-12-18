package com.dispatchflow;

import com.dispatchflow.planning.application.port.out.TravelTimesTestConfiguration;
import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayDataSource;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * A real PostgreSQL in a container, with DispatchFlow's two database roles (ADR-041, ADR-145), and the
 * test classpath's persistence setup. The core connects as {@code app}, as it does everywhere. Nothing
 * else migrates this throwaway database, so the {@code test} profile and {@link
 * TestDispatchFlowApplication} turn Flyway on in the core's JVM, on a pool of its own connected as
 * {@code dispatchflow_owner}: one of the two exceptions ADR-145 makes to the migrate step, for the
 * tests and {@code just core-run} alone (ADR-146 decision 4). It also brings the tests' travel times,
 * {@link TravelTimesTestConfiguration}, so a solve there needs no road network (#197), and points the
 * optimizer client at {@code just optimizer-run} (#198).
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({TestPersistenceConfiguration.class, TravelTimesTestConfiguration.class})
public class TestcontainersConfiguration {

    /**
     * Where {@code just optimizer-run} listens. The main configuration gives no address, so a
     * deployment must, and a test resource named {@code application.properties} would hide the main
     * one, so the tests and {@code just core-run} get theirs here (#198).
     */
    private static final String LOCAL_OPTIMIZER = "http://localhost:8000";

    /** compose.dev.yaml's tag; {@code just infra-check} fails when the two differ (ADR-152). */
    private static final DockerImageName POSTGRES_IMAGE = DockerImageName.parse("postgres:18.7");

    /**
     * The server's command: Testcontainers' own {@code fsync=off}, which a throwaway database can
     * afford, then compose.dev.yaml's server settings (#250), so the tests' server keeps its log as
     * the stack's does and leaves its messages untranslated, which the core refuses to start without
     * (ADR-152).
     */
    private static final String[] POSTGRES_COMMAND = {
        "postgres",
        "-c",
        "fsync=off",
        "-c",
        "log_error_verbosity=terse",
        "-c",
        "log_parameter_max_length=0",
        "-c",
        "log_parameter_max_length_on_error=0",
        "-c",
        "lc_messages=C"
    };

    /**
     * A script that makes the tests' database default to {@code REPEATABLE READ}, so every session a
     * pool fails to pin to {@code READ COMMITTED} shows it (ADR-162). It is no server option: the
     * stack's command must equal {@link #POSTGRES_COMMAND} but for {@code fsync=off}, which {@code
     * just infra-check} checks.
     */
    private static final String ISOLATION_DEFAULT = "postgres-test-initdb/isolation-default.sql";

    /** Where the container's entrypoint runs it, beside the roles' script, as the database first starts. */
    private static final String CONTAINER_ISOLATION_DEFAULT = "/docker-entrypoint-initdb.d/isolation-default.sql";

    /** Flyway holds both while it migrates, its main and its migration connection; tests reuse them. */
    private static final int OWNER_POOL_SIZE = 2;

    /**
     * A new, unstarted PostgreSQL container that creates both roles as it first starts, for a test
     * that needs an empty database of its own.
     *
     * @param roles the roles, with their passwords
     * @return the container
     */
    static PostgreSQLContainer postgres(DatabaseRoles roles) {
        return roles.createIn(new PostgreSQLContainer(POSTGRES_IMAGE).withCommand(POSTGRES_COMMAND))
                .withCopyFileToContainer(
                        MountableFile.forClasspathResource(ISOLATION_DEFAULT), CONTAINER_ISOLATION_DEFAULT);
    }

    @Bean
    DatabaseRoles databaseRoles() {
        return new DatabaseRoles();
    }

    @Bean
    PostgreSQLContainer postgresContainer(DatabaseRoles roles) {
        return postgres(roles);
    }

    @Bean
    JdbcConnectionDetails appConnection(PostgreSQLContainer postgresContainer, DatabaseRoles roles) {
        return roles.appConnection(postgresContainer);
    }

    /**
     * The owner's pool, which Flyway runs on. It binds the core's own pool settings, so its sessions
     * run as the core's do: in UTC, without the server's error detail, with the same lock timeout,
     * and at READ COMMITTED, whatever the database's default.
     * Spring Boot binds them after this method returns, so a core pool setting of a name or a size
     * would replace the ones set here; {@code application.properties} sets neither.
     */
    @Bean(defaultCandidate = false)
    @FlywayDataSource
    @DatabaseOwner
    @ConfigurationProperties("spring.datasource.hikari")
    HikariDataSource ownerDataSource(PostgreSQLContainer postgresContainer, DatabaseRoles roles) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(postgresContainer.getJdbcUrl());
        dataSource.setUsername(DatabaseRoles.OWNER);
        dataSource.setPassword(roles.ownerPassword());
        dataSource.setPoolName("owner");
        dataSource.setMaximumPoolSize(OWNER_POOL_SIZE);
        return dataSource;
    }

    /**
     * Runs a test's SQL as the owner, for the rows the core itself must not write or can't read
     * (ADR-145). It joins no transaction: each statement commits on its own.
     */
    @Bean(defaultCandidate = false)
    @DatabaseOwner
    JdbcClient ownerJdbcClient(@DatabaseOwner DataSource ownerDataSource) {
        return JdbcClient.create(ownerDataSource);
    }

    /**
     * Points the core's optimizer client at {@link #LOCAL_OPTIMIZER}, as {@code
     * dispatchflow.optimizer.base-url} (#198).
     *
     * @return the registrar
     */
    @Bean
    DynamicPropertyRegistrar optimizerBaseUrl() {
        return properties -> properties.add("dispatchflow.optimizer.base-url", () -> LOCAL_OPTIMIZER);
    }
}
