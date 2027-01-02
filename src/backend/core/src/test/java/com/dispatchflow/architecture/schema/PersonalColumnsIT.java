package com.dispatchflow.architecture.schema;

import static java.util.stream.Collectors.groupingBy;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseRoles;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.architecture.ProductionClasses;
import com.dispatchflow.architecture.schema.DataInventory.PersonalColumnEntry;
import com.dispatchflow.architecture.schema.MappedColumns.MappedColumn;
import com.dispatchflow.shared.PersonalColumn;
import com.tngtech.archunit.core.domain.JavaField;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The columns marked {@link PersonalColumn} are the ones the data inventory lists, and each column
 * that holds a {@code PersonalData} value is marked, bar the company's own (NFR-72, NFR-261,
 * ADR-075, ADR-181). Whether another column, such as one of free text, holds personal data is left
 * to review. Once the command that answers a person's request is built, it finds a person's columns
 * through that list, so a column missing from it would never be exported, corrected or anonymized
 * on request. Whether each aggregate's anonymizing or erasing method clears every such column is
 * left to review too.
 *
 * <p>It reads the columns from Hibernate's mapping ({@link MappedColumns}), the inventory from its
 * file ({@link DataInventory}), and the module schemas' columns from {@code pg_attribute} as {@code
 * app}, so a column no entity maps can't hold personal data out of the mapping's sight (ADR-128
 * decision 2). The test fixture's schema and the event registry's are no module's, and are left out.
 */
@IntegrationTest
class PersonalColumnsIT {

    /**
     * Attributes whose type is a personal value but which hold the company's own data, so they are
     * neither marked nor listed: a depot's place is no person's.
     */
    private static final Set<String> COMPANY_VALUES = Set.of("Depot.location");

    /**
     * The columns no entity maps, each with its reason in data-model.md's "Choices worth knowing"
     * (ADR-128 decision 2). None holds personal data, and a new one joins only once that is checked.
     */
    private static final Set<String> UNMAPPED_COLUMNS = Set.of(
            "fleet.driver.registration_order",
            "liveops.route_run.delivery_date",
            "liveops.alert.delivery_date",
            "reporting.baseline.outcome",
            "messaging.counted_answer.answer_id",
            "messaging.counted_answer.day",
            "orders.geocode_tries.day",
            "orders.geocode_tries.tried");

    /**
     * Every column of every relation in the module schemas that holds rows, as {@code
     * <schema>.<table>.<column>}: tables, partitioned tables, materialized views and foreign tables. A
     * plain view holds none, and a partition repeats its parent's columns.
     */
    private static final String MODULE_COLUMNS = """
            SELECT n.nspname || '.' || c.relname || '.' || a.attname
            FROM pg_catalog.pg_attribute a
            JOIN pg_catalog.pg_class c ON c.oid = a.attrelid
            JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname IN (:schemas) AND c.relkind IN ('r', 'p', 'm', 'f') AND NOT c.relispartition
              AND a.attnum > 0 AND NOT a.attisdropped
            """;

    /** What a new personal column needs, named when a mark or a row is missing or left over. */
    private static final String HOW_TO_FIX = "a personal column's attribute carries @PersonalColumn, and the"
            + " column has a row in data-inventory.md under its module, naming the same field path (ADR-181)";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenTheMarkedColumns_WhenTheInventoryIsRead_ThenItListsEachOfThem() {
        Set<String> listed = readInventory().keySet();

        assertThat(readModuleColumns().stream()
                        .filter(MappedColumn::isMarkedPersonal)
                        .filter(column -> !listed.contains(column.tableAndColumn()))
                        .map(column -> column.tableAndColumn() + ", which " + column.path() + " maps")
                        .sorted())
                .as("every marked column is in the data inventory: %s", HOW_TO_FIX)
                .isEmpty();
    }

    @Test
    void GivenTheInventory_WhenTheMappingIsRead_ThenEachColumnItListsIsMarked() {
        Set<String> marked = readModuleColumns().stream()
                .filter(MappedColumn::isMarkedPersonal)
                .map(MappedColumn::tableAndColumn)
                .collect(Collectors.toSet());

        assertThat(readInventory().keySet().stream()
                        .filter(column -> !marked.contains(column))
                        .sorted())
                .as(
                        "every column the inventory lists is marked personal; one that holds no personal data any"
                                + " more leaves the inventory: %s",
                        HOW_TO_FIX)
                .isEmpty();
    }

    @Test
    void GivenEveryColumnHoldingAPersonalValue_WhenItsMarksAreRead_ThenItIsMarked() {
        assertThat(readModuleColumns().stream()
                        .filter(MappedColumn::holdsPartOfAPersonalValue)
                        .filter(column -> !isCompanyValue(column))
                        .filter(column -> !column.isMarkedPersonal())
                        .map(column -> column.path() + " (" + column.tableAndColumn() + ", a "
                                + column.javaType().getSimpleName() + ")")
                        .sorted())
                .as(
                        "an attribute whose value implements PersonalData is personal unless it holds the company's own"
                                + " data, which PersonalColumnsIT.COMPANY_VALUES names: %s",
                        HOW_TO_FIX)
                .isEmpty();
    }

    @Test
    void GivenTheModuleSchemas_WhenTheirColumnsAreRead_ThenEachIsMappedOrKnownToBeUnmapped() {
        Set<String> inDatabase = Set.copyOf(jdbc.sql(MODULE_COLUMNS)
                .param("schemas", DatabaseRoles.MODULE_SCHEMAS)
                .query(String.class)
                .list());
        Set<String> mapped =
                readModuleColumns().stream().map(MappedColumn::tableAndColumn).collect(Collectors.toSet());

        assertThat(inDatabase.stream()
                        .filter(column -> !mapped.contains(column) && !UNMAPPED_COLUMNS.contains(column))
                        .sorted())
                .as("a column no entity maps can hold personal data out of the marks' sight: map it, or check it"
                        + " holds none and add it to PersonalColumnsIT.UNMAPPED_COLUMNS and data-model.md")
                .isEmpty();
        assertThat(UNMAPPED_COLUMNS)
                .as("each column known to be unmapped still exists, and is still unmapped")
                .allMatch(inDatabase::contains)
                .noneMatch(mapped::contains);
    }

    @Test
    void GivenTheInventory_WhenEachFieldIsComparedWithTheMapping_ThenItNamesThePathThatMapsItsColumn() {
        Map<String, Set<String>> pathsByColumn = readModuleColumns().stream()
                .collect(groupingBy(
                        MappedColumn::tableAndColumn, Collectors.mapping(MappedColumn::path, Collectors.toSet())));

        assertThat(readInventory().values().stream()
                        .filter(entry -> !pathsByColumn
                                .getOrDefault(entry.column(), Set.of())
                                .contains(entry.field()))
                        .map(entry -> entry.column() + " names " + entry.field() + ", but the mapping holds it at "
                                + pathsByColumn.getOrDefault(entry.column(), Set.of("nothing: no entity maps it")))
                        .sorted())
                .as("each inventory row's Field is the path of the attribute that maps its column")
                .isEmpty();
    }

    @Test
    void GivenEveryFieldMarkedPersonal_WhenTheMappingIsWalked_ThenEachMapsAColumn() {
        Set<Field> onAPath = readModuleColumns().stream()
                .filter(MappedColumn::isMarkedPersonal)
                .flatMap(column -> column.fields().stream())
                .collect(Collectors.toSet());

        assertThat(ProductionClasses.ALL.stream()
                        .flatMap(type -> type.getFields().stream())
                        .filter(field -> field.isAnnotatedWith(PersonalColumn.class))
                        .map(JavaField::reflect)
                        .filter(field -> !onAPath.contains(field))
                        .map(field -> field.getDeclaringClass().getName() + "." + field.getName())
                        .sorted())
                .as("@PersonalColumn goes only on a field the mapping stores, so each mark covers a column")
                .isEmpty();
    }

    /**
     * The typed check passes when nothing holds a personal value, so it is pinned on both sides: a
     * converted value type and the parts of a value over several columns hold one; a preview row's
     * date and a comment's time, plain parts of a row type that implements {@code PersonalData}, don't.
     */
    @Test
    void GivenValuesAndRowsOfPersonalTypes_WhenTheMappingIsWalked_ThenOnlyTheValuesColumnsHoldAPersonalValue() {
        Map<String, Boolean> holdsAPersonalValueByPath = readModuleColumns().stream()
                .filter(column -> column.role() == MappedColumns.Role.VALUE)
                .collect(Collectors.toMap(
                        MappedColumn::path,
                        MappedColumn::holdsPartOfAPersonalValue,
                        (first, second) -> first || second));

        assertThat(holdsAPersonalValueByPath)
                .containsEntry("Customer.phone", true)
                .containsEntry("Customer.locationPoint.latitude", true)
                .containsEntry("Depot.location.latitude", true)
                .containsEntry("ImportBatch.rows.date", false)
                .containsEntry("RatingRequest.comments.receivedAt", false);
    }

    @Test
    void GivenTheCompanysOwnValues_WhenTheMappingIsRead_ThenEachStillMapsAColumn() {
        Set<String> paths = readModuleColumns().stream().map(MappedColumn::path).collect(Collectors.toSet());

        assertThat(COMPANY_VALUES)
                .as("each exempted company value still maps a column, so the exemption isn't stale")
                .allMatch(value -> paths.stream().anyMatch(path -> path.startsWith(value + ".")));
    }

    /** The comparisons above pass on empty lists too; the inventory and the marks hold the customer's phone. */
    @Test
    void GivenTheCustomersPhone_WhenTheMarksAndTheInventoryAreRead_ThenItIsFoundInBoth() {
        String customersPhone = "orders.customer.phone";

        assertThat(readModuleColumns().stream()
                        .filter(MappedColumn::isMarkedPersonal)
                        .map(MappedColumn::tableAndColumn))
                .as("the marked columns")
                .contains(customersPhone);
        assertThat(readInventory()).as("the inventory's columns").containsKey(customersPhone);
    }

    private List<MappedColumn> readModuleColumns() {
        return MappedColumns.of(entityManagerFactory).stream()
                .filter(column -> DatabaseRoles.MODULE_SCHEMAS.contains(schemaOf(column.table())))
                .toList();
    }

    private static Map<String, PersonalColumnEntry> readInventory() {
        return DataInventory.readPersonalColumns().stream()
                .collect(Collectors.toMap(PersonalColumnEntry::column, Function.identity()));
    }

    private static boolean isCompanyValue(MappedColumn column) {
        return COMPANY_VALUES.stream().anyMatch(value -> column.path().startsWith(value + "."));
    }

    private static String schemaOf(String table) {
        return table.substring(0, table.indexOf('.'));
    }
}
