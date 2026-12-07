package com.dispatchflow.architecture.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseRoles;
import com.dispatchflow.IntegrationTest;
import java.util.List;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Each module owns one PostgreSQL schema of its name (ADR-041, NFR-77), which {@code V1} creates
 * for the eight modules of {@link ApplicationRules#MODULE_GRAPH}. Every integration test's context
 * checks each mapping against the schema, but no mapping exists for a module that has no tables
 * yet, so only this test fails when a module joins the graph without its schema, or a schema stays
 * behind for a module that left it.
 *
 * <p>It reads {@code pg_namespace}, which lists every schema whoever made it, as {@code app}, which
 * may read the catalog: {@code information_schema.schemata} would hide a schema the reader holds no
 * privilege on, such as one an init script makes as the superuser. It sits beside {@link
 * ApplicationRules}, whose package-private graph it reads.
 */
@IntegrationTest
class ModuleSchemasIT {

    /** What a module that joins the graph needs, named when its schema is missing. */
    private static final String A_NEW_MODULE_NEEDS =
            "a new module needs a migration that creates its schema and grants app what its adapters run"
                    + " (ADR-145), and a place in DatabaseRoles.MODULE_SCHEMAS";

    /** What a schema no module owns needs, named when one is found. */
    private static final String A_SCHEMA_OF_NO_MODULE_NEEDS =
            "a schema no module owns needs a migration that drops it, or, if it belongs to no module on"
                    + " purpose, a place among this test's exclusions";

    /** The schemas every PostgreSQL database has: the default one and the SQL standard's views. */
    private static final Set<String> STANDARD_SCHEMAS = Set.of("public", "information_schema");

    /** PostgreSQL reserves this prefix for its own schemas: the catalog, TOAST and temporary ones. */
    private static final String SYSTEM_SCHEMA_PREFIX = "pg_";

    /** The schema of the test migration {@code V0_1}, which holds the fixture aggregate's tables. */
    private static final String FIXTURE_SCHEMA = "persistence_fixture";

    private static final String SCHEMAS = "SELECT nspname FROM pg_catalog.pg_namespace";

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private Flyway flyway;

    /** The event publication registry's schema ({@code V13}, ADR-166), which belongs to no module. */
    @Value("${spring.modulith.events.jdbc.schema}")
    private String registrySchema;

    @Test
    void GivenTheMigratedDatabase_WhenItsSchemasAreListed_ThenEveryModuleSchemaExists() {
        assertThat(schemas())
                .as("every module of the graph has a schema of its name: %s", A_NEW_MODULE_NEEDS)
                .containsAll(ApplicationRules.MODULE_GRAPH.keySet());
    }

    /**
     * The schemas beside PostgreSQL's own, the fixture's and the registry's are exactly the modules',
     * one each: none is missing, none is left over, and none is spelled another way, such as a quoted
     * {@code "Planning"} beside {@code planning}. A missing one also fails the first test, which
     * names only that.
     */
    @Test
    void GivenTheModuleGraph_WhenTheSchemasAreListed_ThenEachModuleHasExactlyOneSchemaOfItsName() {
        List<String> moduleSchemas = schemas().stream()
                .filter(schema -> !STANDARD_SCHEMAS.contains(schema))
                .filter(schema -> !schema.startsWith(SYSTEM_SCHEMA_PREFIX))
                .filter(schema -> !schema.equals(FIXTURE_SCHEMA))
                .filter(schema -> !schema.equals(registrySchema))
                .toList();

        assertThat(moduleSchemas)
                .as(
                        "the schemas but PostgreSQL's own, the fixture's and the registry's are the modules', one"
                                + " each: %s; %s",
                        A_NEW_MODULE_NEEDS, A_SCHEMA_OF_NO_MODULE_NEEDS)
                .containsExactlyInAnyOrderElementsOf(ApplicationRules.MODULE_GRAPH.keySet());
    }

    /**
     * The role tests try {@code app}'s privileges on each module schema by name, so their list
     * follows the graph, or a new module's schema would go untried.
     */
    @Test
    void GivenTheModuleGraph_WhenTheRoleTestsListTheModuleSchemas_ThenTheyListExactlyItsModules() {
        assertThat(DatabaseRoles.MODULE_SCHEMAS)
                .as("DatabaseRoles.MODULE_SCHEMAS lists each module of the graph once: %s", A_NEW_MODULE_NEEDS)
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(ApplicationRules.MODULE_GRAPH.keySet());
    }

    @Test
    void GivenTheMigrations_WhenFlywayIsAskedForItsState_ThenNothingIsPendingOrFailed() {
        MigrationInfoService info = flyway.info();

        assertThat(info.pending()).as("migrations Flyway has yet to apply").isEmpty();
        assertThat(info.all())
                .as("every migration Flyway knows of, the test fixtures' included, has applied")
                .isNotEmpty()
                .extracting(MigrationInfo::getState)
                .containsOnly(MigrationState.SUCCESS);
    }

    private List<String> schemas() {
        return jdbc.sql(SCHEMAS).query(String.class).list();
    }
}
