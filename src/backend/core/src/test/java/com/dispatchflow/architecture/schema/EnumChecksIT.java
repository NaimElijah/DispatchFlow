package com.dispatchflow.architecture.schema;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toCollection;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.architecture.schema.MappedColumns.MappedColumn;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Each column that stores an enum has a {@code *_known} CHECK listing exactly the enum's constants,
 * and each such CHECK guards a column that stores one (#246, ADR-180). The two lists live apart, the
 * enum in Java and the CHECK in a migration, and nothing else compares them: a constant added to the
 * enum alone passes every other test and starts the app, and its first write is refused with 23514.
 *
 * <p>It reads the columns from Hibernate's mapping ({@link MappedColumns}) and the CHECKs from
 * {@code pg_constraint} as {@code app}, which may read the catalog whoever owns the table. An enum
 * that several tables store, such as a drop reason, is checked in each, so a failure names every
 * CHECK a new constant must reach.
 */
@IntegrationTest
class EnumChecksIT {

    /**
     * Every {@code *_known} CHECK in the database, on any schema's table. A partition or a child table
     * inherits its parent's under the same name, so only a CHECK defined on its own table is read.
     */
    private static final String KNOWN_CHECKS = """
            SELECT c.conname AS name, n.nspname || '.' || t.relname AS table_name,
                   pg_get_constraintdef(c.oid) AS definition
            FROM pg_catalog.pg_constraint c
            JOIN pg_catalog.pg_class t ON t.oid = c.conrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace
            WHERE c.contype = 'c' AND c.conislocal AND c.conname LIKE '%\\_known'
            """;

    /** The fixture aggregate's status, an enum column with its CHECK in {@code V0_1}. */
    private static final String FIXTURE_ENUM_COLUMN = "persistence_fixture.ledger.status";

    /** How to bring a CHECK in line with its enum, named in each failure. */
    private static final String HOW_TO_FIX = "a new migration drops each CHECK named and adds it again with the"
            + " enum's constants, as ADR-180 decision 6 says; an applied migration is never edited (ADR-041)";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenEveryKnownCheck_WhenComparedWithTheEnumItsColumnStores_ThenItAllowsExactlyTheEnumsConstants() {
        Map<String, List<MappedColumn>> enumColumns = readEnumColumns();
        List<String> mismatches = new ArrayList<>();
        for (KnownCheck check : readKnownChecks()) {
            check.allowedValues().forEach((column, allowed) -> {
                for (MappedColumn mapped : enumColumns.getOrDefault(check.table() + "." + column, List.of())) {
                    SortedSet<String> constants = constantNamesOf(mapped.javaType());
                    if (!constants.equals(new TreeSet<>(allowed))) {
                        mismatches.add(describeMismatch(check, mapped, constants, allowed));
                    }
                }
            });
        }

        assertThat(mismatches.stream().sorted())
                .as("each *_known CHECK allows exactly the constants of the enum its column stores: %s", HOW_TO_FIX)
                .isEmpty();
    }

    @Test
    void GivenEveryKnownCheck_WhenItsColumnsAreLookedUpInTheMapping_ThenEachStoresAnEnum() {
        Map<String, List<MappedColumn>> mapped =
                MappedColumns.of(entityManagerFactory).stream().collect(groupingBy(MappedColumn::tableAndColumn));
        List<String> notEnumColumns = new ArrayList<>();
        for (KnownCheck check : readKnownChecks()) {
            for (String column : check.allowedValues().keySet()) {
                List<MappedColumn> mappings = mapped.getOrDefault(check.table() + "." + column, List.of());
                if (mappings.isEmpty()) {
                    notEnumColumns.add(
                            check.name() + " guards " + check.table() + "." + column + ", which no entity maps");
                }
                mappings.stream()
                        .filter(mapping -> !mapping.holdsAnEnum())
                        .forEach(mapping -> notEnumColumns.add(check.name() + " guards " + mapping.tableAndColumn()
                                + ", which " + mapping.path() + " maps as "
                                + mapping.javaType().getName()
                                + ", not an enum"));
            }
        }

        assertThat(notEnumColumns.stream().sorted())
                .as("a *_known CHECK guards a column that stores an enum; one that guards anything else is"
                        + " renamed, or dropped by a new migration")
                .isEmpty();
    }

    @Test
    void GivenEveryEnumColumnTheMappingStores_WhenTheKnownChecksAreRead_ThenOneGuardsIt() {
        Set<String> guarded = readGuardedColumns();

        assertThat(readEnumColumns().entrySet().stream()
                        .filter(column -> !guarded.contains(column.getKey()))
                        .map(column -> column.getKey() + ", which " + joinedPathsOf(column.getValue()) + " maps")
                        .sorted())
                .as("every column that stores an enum has a *_known CHECK listing its constants, added by the"
                        + " migration that adds the column, so a value the enum lacks is refused (#246)")
                .isEmpty();
    }

    /**
     * The three comparisons above pass on empty lists too. The fixture aggregate's status column is an
     * enum column with its CHECK, so it proves that both sides are read.
     */
    @Test
    void GivenTheFixtureAggregate_WhenTheMappingAndTheChecksAreRead_ThenItsEnumColumnIsFoundOnBothSides() {
        assertThat(readEnumColumns())
                .as("the columns the mapping stores an enum in")
                .containsKey(FIXTURE_ENUM_COLUMN);
        assertThat(readGuardedColumns())
                .as("the columns a *_known CHECK guards")
                .contains(FIXTURE_ENUM_COLUMN);
    }

    private List<KnownCheck> readKnownChecks() {
        return jdbc.sql(KNOWN_CHECKS)
                .query((row, number) -> KnownCheck.parse(
                        row.getString("name"), row.getString("table_name"), row.getString("definition")))
                .list();
    }

    /** Each column some {@code *_known} CHECK names, as {@code <schema>.<table>.<column>}. */
    private Set<String> readGuardedColumns() {
        return readKnownChecks().stream()
                .flatMap(check -> check.allowedValues().keySet().stream().map(column -> check.table() + "." + column))
                .collect(Collectors.toSet());
    }

    private Map<String, List<MappedColumn>> readEnumColumns() {
        return MappedColumns.of(entityManagerFactory).stream()
                .filter(MappedColumn::holdsAnEnum)
                .collect(groupingBy(MappedColumn::tableAndColumn));
    }

    private static SortedSet<String> constantNamesOf(Class<?> enumType) {
        return Arrays.stream(enumType.getEnumConstants())
                .map(constant -> ((Enum<?>) constant).name())
                .collect(toCollection(TreeSet::new));
    }

    private static String describeMismatch(
            KnownCheck check, MappedColumn mapped, SortedSet<String> constants, Set<String> allowed) {
        SortedSet<String> missing = new TreeSet<>(constants);
        missing.removeAll(allowed);
        SortedSet<String> extra = new TreeSet<>(allowed);
        extra.removeAll(constants);
        List<String> differences = new ArrayList<>();
        if (!missing.isEmpty()) {
            differences.add("lacks " + missing);
        }
        if (!extra.isEmpty()) {
            differences.add("allows " + extra + ", which the enum doesn't have");
        }
        return mapped.javaType().getName() + ": " + check.name() + " on " + mapped.tableAndColumn() + " ("
                + mapped.path() + ") " + String.join(" and ", differences);
    }

    private static String joinedPathsOf(List<MappedColumn> columns) {
        return columns.stream().map(MappedColumn::path).sorted().collect(Collectors.joining(" and "));
    }
}
