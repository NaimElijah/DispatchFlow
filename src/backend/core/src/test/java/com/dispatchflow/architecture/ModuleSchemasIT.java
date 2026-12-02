package com.dispatchflow.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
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
 * yet, so only this test fails when a ninth module joins the graph without its schema, or a
 * schema stays behind for a module that left it.
 *
 * <p>It reads the schemas as the owner, who owns them all: {@code app} sees only the schemas it
 * holds a privilege on. It sits beside {@link ApplicationRules}, whose package-private graph it
 * reads.
 */
@IntegrationTest
class ModuleSchemasIT {

    /** What a new module needs besides its place in the graph, named in each failure. */
    private static final String A_NEW_MODULE_NEEDS =
            "a new module needs a migration that creates its schema and grants app what its adapters run"
                    + " (ADR-145), and a place in DatabaseRolesIT.MODULE_SCHEMAS";

    /** The schemas every PostgreSQL database has: the default one and the SQL standard's views. */
    private static final Set<String> STANDARD_SCHEMAS = Set.of("public", "information_schema");

    /** PostgreSQL reserves this prefix for its own schemas: the catalog, TOAST and temporary ones. */
    private static final String SYSTEM_SCHEMA_PREFIX = "pg_";

    /** The schema of the test migration {@code V0_1}, which holds the fixture aggregate's tables. */
    private static final String FIXTURE_SCHEMA = "persistence_fixture";

    private static final String SCHEMAS = "SELECT schema_name FROM information_schema.schemata";

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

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
                        "the schemas beside PostgreSQL's own, the fixture's and the registry's are exactly the"
                                + " modules', one each, so none is left over or spelled another way: %s",
                        A_NEW_MODULE_NEEDS)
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
        return owner.sql(SCHEMAS).query(String.class).list();
    }
}
