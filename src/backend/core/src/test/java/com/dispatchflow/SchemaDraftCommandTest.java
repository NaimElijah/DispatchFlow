package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.application.port.out.LiveUpdates;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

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
                        "spring.profiles.active=" + DatabaseSessionGuard.SCHEMA_DRAFT,
                        DRAFT_TARGET + folder.resolve("schema-draft.sql"))
                .run(context -> assertThat(context)
                        .hasNotFailed()
                        .hasSingleBean(EntityManagerFactory.class)
                        .doesNotHaveBean(OpenPlan.class)
                        .doesNotHaveBean(LiveUpdates.class)
                        .doesNotHaveBean(DatabaseSessionGuard.class));
    }
}
