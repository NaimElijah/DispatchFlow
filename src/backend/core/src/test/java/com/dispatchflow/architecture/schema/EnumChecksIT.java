package com.dispatchflow.architecture.schema;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.architecture.schema.MappedColumns.MappedColumn;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Each column an entity maps to an enum has a {@code *_known} CHECK listing exactly the enum's
 * constants, and each such CHECK guards a column mapped to one (ADR-180). The two lists live apart,
 * the enum in Java and the CHECK in a migration, and nothing else compares them: a constant added
 * to the enum alone passes a test that never writes it and still starts the app, and its first
 * write is refused with 23514.
 *
 * <p>Each other CHECK, partial index condition and column default that names an enum column's value
 * names only the enum's constants (ADR-183). A renamed constant left there either refuses rows of
 * the new name, or silently stops a CHECK or a unique index from guarding them. A column a foreign
 * key ties to an enum column holds that enum too, though no entity maps it.
 *
 * <p>It reads the columns from Hibernate's mapping ({@link MappedColumns}) and the rest from the
 * catalog as {@code app}, which may read the catalog whoever owns the table. An enum that several
 * tables store, such as a drop reason, is checked in each, so a failure names every {@code *_known}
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

    /**
     * The other places the schema names a column's value, as PostgreSQL prints them: each CHECK not
     * named {@code *_known}, each partial index's condition, and each column's default, which reads
     * as the column compared with it.
     */
    private static final String OTHER_PLACES = """
            SELECT 'CHECK ' || c.conname AS place, n.nspname || '.' || t.relname AS table_name,
                   pg_get_constraintdef(c.oid) AS expression
            FROM pg_catalog.pg_constraint c
            JOIN pg_catalog.pg_class t ON t.oid = c.conrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace
            WHERE c.contype = 'c' AND c.conislocal AND c.conname NOT LIKE '%\\_known'
            UNION ALL
            SELECT 'index ' || x.relname, n.nspname || '.' || t.relname, pg_get_expr(i.indpred, i.indrelid)
            FROM pg_catalog.pg_index i
            JOIN pg_catalog.pg_class x ON x.oid = i.indexrelid
            JOIN pg_catalog.pg_class t ON t.oid = i.indrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace
            WHERE i.indpred IS NOT NULL
            UNION ALL
            SELECT 'default of ' || a.attname, n.nspname || '.' || t.relname,
                   quote_ident(a.attname) || ' = ' || pg_get_expr(d.adbin, d.adrelid)
            FROM pg_catalog.pg_attrdef d
            JOIN pg_catalog.pg_attribute a ON a.attrelid = d.adrelid AND a.attnum = d.adnum
            JOIN pg_catalog.pg_class t ON t.oid = d.adrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace
            """;

    /** Each pair of columns a foreign key ties, as {@code <schema>.<table>.<column>}. */
    private static final String FOREIGN_KEY_COLUMNS = """
            SELECT n.nspname || '.' || t.relname || '.' || a.attname AS referencing,
                   fn.nspname || '.' || ft.relname || '.' || fa.attname AS referenced
            FROM pg_catalog.pg_constraint c
            CROSS JOIN LATERAL unnest(c.conkey, c.confkey) AS k(attnum, referenced_attnum)
            JOIN pg_catalog.pg_class t ON t.oid = c.conrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = t.relnamespace
            JOIN pg_catalog.pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum
            JOIN pg_catalog.pg_class ft ON ft.oid = c.confrelid
            JOIN pg_catalog.pg_namespace fn ON fn.oid = ft.relnamespace
            JOIN pg_catalog.pg_attribute fa ON fa.attrelid = c.confrelid AND fa.attnum = k.referenced_attnum
            WHERE c.contype = 'f'
            """;

    /** Every table and partitioned table, as {@code <schema>.<table>}. */
    private static final String TABLES = """
            SELECT n.nspname || '.' || c.relname
            FROM pg_catalog.pg_class c
            JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
            WHERE c.relkind IN ('r', 'p')
            """;

    /** The fixture aggregate's status, an enum column with its CHECK in {@code V0_1}. */
    private static final String FIXTURE_ENUM_COLUMN = "persistence_fixture.ledger.status";

    /** The fixture's unmapped copy of a ledger's status, which a foreign key ties to it, from {@code V0_3}. */
    private static final String FIXTURE_COPIED_COLUMN = "persistence_fixture.ledger_status_copy.status";

    /**
     * How to bring a CHECK, an index or a default in line with its enum, named in the failures that
     * compare values with constants.
     */
    private static final String HOW_TO_FIX = "a new migration replaces each CHECK, index or default named with one"
            + " that names the enum's constants, as ADR-180 decision 6 and ADR-183 decision 9 say; an applied"
            + " migration is never edited (ADR-041)";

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

    @Test
    void GivenEveryOtherPlaceTheSchemaNamesAnEnumColumnsValue_WhenRead_ThenEachValueIsOneOfTheEnumsConstants() {
        Map<String, Set<Class<?>>> enumTypes = readEnumTypesByColumn();

        assertThat(readValuesNamedOutsideKnownChecks(enumTypes).stream()
                        .flatMap(named -> enumTypes.get(named.tableAndColumn()).stream()
                                .filter(enumType -> !constantNamesOf(enumType).contains(named.value()))
                                .map(enumType -> named.place() + " on " + named.tableAndColumn() + " names '"
                                        + named.value() + "', which " + enumType.getName() + " doesn't have"))
                        .sorted())
                .as(
                        "a CHECK, a partial index or a default names only the constants of the enum its column"
                                + " stores: %s",
                        HOW_TO_FIX)
                .isEmpty();
    }

    @Test
    void GivenEveryKnownCheck_WhenItsNameIsRead_ThenItStartsWithItsOwnTablesName() {
        List<String> tables = jdbc.sql(TABLES).query(String.class).list();

        assertThat(readKnownChecks().stream()
                        .filter(check -> !findTableNamedByCheck(check, tables).equals(Optional.of(check.table())))
                        .map(check -> check.name() + " on " + check.table() + ", where its name starts with "
                                + findTableNamedByCheck(check, tables).orElse("no table's name"))
                        .sorted())
                .as("a *_known CHECK is named <table>_…_known after its own table, not one whose name starts"
                        + " another's, so its name says where it is (ADR-180 decision 4)")
                .isEmpty();
    }

    /**
     * The comparisons above pass on empty lists too. The fixture aggregate's status column is an enum
     * column with its {@code *_known} CHECK, and {@code V0_3} names its values in a CHECK, a partial
     * index, and a copy's default that only a foreign key ties to it, so the fixture proves that every
     * place is read.
     */
    @Test
    void GivenTheFixtureAggregate_WhenTheMappingAndTheCatalogAreRead_ThenItsEnumColumnIsFoundEverywhere() {
        assertThat(readEnumColumns())
                .as("the columns the mapping stores an enum in")
                .containsKey(FIXTURE_ENUM_COLUMN);
        assertThat(readGuardedColumns())
                .as("the columns a *_known CHECK guards")
                .contains(FIXTURE_ENUM_COLUMN);
        Map<String, Set<Class<?>>> enumTypes = readEnumTypesByColumn();
        assertThat(enumTypes.get(FIXTURE_COPIED_COLUMN))
                .as("the enum a foreign key gives the copied column")
                .isEqualTo(enumTypes.get(FIXTURE_ENUM_COLUMN));
        assertThat(readValuesNamedOutsideKnownChecks(enumTypes))
                .as("the values the fixture names outside its *_known CHECK")
                .contains(
                        new NamedValue("CHECK ledger_closed_is_named", FIXTURE_ENUM_COLUMN, "CLOSED"),
                        new NamedValue("index ledger_open_by_date", FIXTURE_ENUM_COLUMN, "OPEN"),
                        new NamedValue("default of status", FIXTURE_COPIED_COLUMN, "OPEN"));
    }

    /**
     * One value the schema names in an enum column outside its {@code *_known} CHECK.
     *
     * @param place the CHECK, the index or the default that names it
     * @param tableAndColumn the column, as {@code <schema>.<table>.<column>}
     * @param value the value it names
     */
    private record NamedValue(String place, String tableAndColumn, String value) {}

    /** One row of {@link #OTHER_PLACES}, before its values are read. */
    private record OtherPlace(String place, String table, String expression) {}

    /**
     * Each value the places {@link #OTHER_PLACES} reads compare an enum column with.
     *
     * @throws IllegalArgumentException when a place uses an enum column in a way {@link CheckedValues}
     *     can't read
     */
    private List<NamedValue> readValuesNamedOutsideKnownChecks(Map<String, Set<Class<?>>> enumTypes) {
        Map<String, Set<String>> enumColumnsByTable = enumTypes.keySet().stream()
                .collect(groupingBy(EnumChecksIT::tableOf, mapping(EnumChecksIT::nameOf, toSet())));
        List<OtherPlace> places = jdbc.sql(OTHER_PLACES)
                .query((row, number) -> new OtherPlace(
                        row.getString("place"), row.getString("table_name"), row.getString("expression")))
                .list();
        List<NamedValue> named = new ArrayList<>();
        for (OtherPlace place : places) {
            Set<String> columns = enumColumnsByTable.getOrDefault(place.table(), Set.of());
            CheckedValues.parse(place.place(), place.table(), place.expression(), columns)
                    .forEach((column, values) -> values.forEach(
                            value -> named.add(new NamedValue(place.place(), place.table() + "." + column, value))));
        }
        return named;
    }

    /**
     * The enum each column holds: the one the mapping reads it into, or, for a column a foreign key
     * ties to such a column, that column's, followed along a chain of keys.
     */
    private Map<String, Set<Class<?>>> readEnumTypesByColumn() {
        Map<String, Set<Class<?>>> enumTypes = new HashMap<>();
        readEnumColumns()
                .forEach((column, mappings) -> enumTypes.put(
                        column, mappings.stream().map(MappedColumn::javaType).collect(toCollection(HashSet::new))));
        List<Map.Entry<String, String>> keys = jdbc.sql(FOREIGN_KEY_COLUMNS)
                .query((row, number) -> Map.entry(row.getString("referencing"), row.getString("referenced")))
                .list();
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<String, String> key : keys) {
                Set<Class<?>> referenced = enumTypes.getOrDefault(key.getValue(), Set.of());
                grew |= enumTypes
                        .computeIfAbsent(key.getKey(), unused -> new HashSet<>())
                        .addAll(referenced);
            }
        }
        enumTypes.values().removeIf(Set::isEmpty);
        return enumTypes;
    }

    /** The table, in the CHECK's schema, with the longest name the CHECK's name starts with. */
    private static Optional<String> findTableNamedByCheck(KnownCheck check, List<String> tables) {
        String schema = check.table().substring(0, check.table().lastIndexOf('.') + 1);
        return tables.stream()
                .filter(table -> table.startsWith(schema) && check.name().startsWith(nameOf(table) + "_"))
                .max(Comparator.comparingInt(String::length));
    }

    /** The part before the last dot: a column's table, or a table's schema. */
    private static String tableOf(String qualifiedName) {
        return qualifiedName.substring(0, qualifiedName.lastIndexOf('.'));
    }

    /** The part after the last dot: a column's or a table's own name. */
    private static String nameOf(String qualifiedName) {
        return qualifiedName.substring(qualifiedName.lastIndexOf('.') + 1);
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
