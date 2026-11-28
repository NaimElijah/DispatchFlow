package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.application.port.out.LiveUpdates;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * {@code just core-schema-draft}, which runs the jar's entry point with {@value
 * SchemaDraftCommand#NAME} first. It touches no database, so it runs as a unit test. The test
 * classpath's entities, the ArchUnit fixtures among them, join the draft here; the recipe runs on
 * the main classpath alone.
 */
class SchemaDraftCommandTest {

    /** The property that says where Hibernate writes the draft. */
    private static final String DRAFT_TARGET =
            "spring.jpa.properties.jakarta.persistence.schema-generation.scripts.create-target=";

    /** A table the first migration created, so every draft of the mapping holds it. */
    private static final String A_MAPPED_TABLE = "create table planning.plan (";

    /**
     * The draft must start whatever the full core needs: a port whose adapter exists only under
     * {@code dev} or {@code test} stopped it once (#312, ADR-162).
     */
    @Test
    void GivenTheSchemaDraftCommand_WhenTheJarRunsIt_ThenItWritesTheDdlAndReturns(@TempDir Path folder)
            throws IOException {
        Path draft = folder.resolve("schema-draft.sql");

        DispatchFlowApplication.main(new String[] {SchemaDraftCommand.NAME, "--" + DRAFT_TARGET + draft});

        assertThat(Files.readString(draft)).contains(A_MAPPED_TABLE);
    }

    @Test
    void GivenTheSchemaDraftContext_WhenItStarts_ThenItHoldsJpaAndNoUseCaseOrStandIn(@TempDir Path folder) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(SchemaDraftCommand.class)
                .withPropertyValues(
                        "spring.profiles.active=" + SchemaDraftCommand.PROFILE,
                        DRAFT_TARGET + folder.resolve("schema-draft.sql"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(EntityManagerFactory.class)
                        .doesNotHaveBean(OpenPlan.class)
                        .doesNotHaveBean(LiveUpdates.class)
                        .doesNotHaveBean(DatabaseSessionGuard.class)
                        // Hikari starts its pool on the first getConnection that reaches a server.
                        .satisfies(started -> assertThat(
                                        started.getBean(HikariDataSource.class).getHikariPoolMXBean())
                                .isNull()));
    }

    /**
     * No bean asks the data source for a connection. The pool's own state can't show it here: with
     * no server at the placeholder URL a request fails, Hikari keeps no pool, and Hibernate may
     * carry on without the metadata it asked for.
     */
    @Test
    void GivenTheSchemaDraftContext_WhenItStarts_ThenNoConnectionIsAskedFor(@TempDir Path folder) {
        AtomicInteger asked = new AtomicInteger();

        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(SchemaDraftCommand.class)
                .withBean(BeanPostProcessor.class, () -> countingConnectionsOf(asked))
                .withPropertyValues(
                        "spring.profiles.active=" + SchemaDraftCommand.PROFILE,
                        DRAFT_TARGET + folder.resolve("schema-draft.sql"))
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(EntityManagerFactory.class));

        assertThat(asked).hasValue(0);
    }

    /** Wraps the data source so that each request for a connection counts, whether it succeeds or not. */
    private static BeanPostProcessor countingConnectionsOf(AtomicInteger asked) {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (!(bean instanceof DataSource source)) {
                    return bean;
                }
                return new DelegatingDataSource(source) {
                    @Override
                    public Connection getConnection() throws SQLException {
                        asked.incrementAndGet();
                        return super.getConnection();
                    }

                    @Override
                    public Connection getConnection(String username, String password) throws SQLException {
                        asked.incrementAndGet();
                        return super.getConnection(username, password);
                    }
                };
            }
        };
    }
}
