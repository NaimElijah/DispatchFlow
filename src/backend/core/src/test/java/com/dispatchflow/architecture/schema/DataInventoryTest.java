package com.dispatchflow.architecture.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.dispatchflow.architecture.schema.DataInventory.PersonalColumnEntry;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link DataInventory} reads each table of personal columns, and refuses a row it can't read. */
class DataInventoryTest {

    private static final String SEPARATOR = "|---|---|---|---|---|---|";
    private static final String PHONE_ROW =
            "| `orders.customer.phone` | `Customer.phone` | Phone number | FR-59 | NFR-184 | Admin, Dispatcher |";
    private static final String NAME_ROW =
            "| `fleet.driver.name` | `Driver.contact.name` | Name | FR-132 | NFR-184 | Admin, Dispatcher |";

    @Test
    void GivenTwoModulesTables_WhenParsed_ThenEveryRowOfBothIsRead() {
        List<PersonalColumnEntry> entries = DataInventory.parse(List.of(
                "## Personal data",
                "### Orders",
                DataInventory.HEADER,
                SEPARATOR,
                PHONE_ROW,
                "",
                "### Fleet",
                DataInventory.HEADER,
                SEPARATOR,
                NAME_ROW,
                "Text after the table."));

        assertThat(entries)
                .containsExactly(
                        new PersonalColumnEntry("orders.customer.phone", "Customer.phone"),
                        new PersonalColumnEntry("fleet.driver.name", "Driver.contact.name"));
    }

    @Test
    void GivenAFieldPath_WhenItsFieldNameIsAsked_ThenItIsThePathsLastPart() {
        assertThat(new PersonalColumnEntry("fleet.driver.name", "Driver.contact.name").fieldName())
                .isEqualTo("name");
    }

    @Test
    void GivenATableWithoutItsSeparator_WhenParsed_ThenItIsRefusedNamingTheLine() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(DataInventory.HEADER, PHONE_ROW)))
                .withMessageContaining("line 2");
    }

    @Test
    void GivenATableUnderAChangedHeader_WhenParsed_ThenItIsRefusedNamingTheLine() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(
                        DataInventory.HEADER,
                        SEPARATOR,
                        PHONE_ROW,
                        "",
                        "| Column | Field | Kind of data | Why kept | Kept until | Who can read | Legal basis |")))
                .withMessageContaining("line 5");
    }

    /**
     * A table put inside a list item is indented, one in a quote starts with {@code >}, and one written
     * by hand may pad its cells or change their case. Each header would be skipped, and its rows with
     * it, if only the exact header were looked for.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "  | Column | Field | Kind of data | Why kept | Kept until | Who can read |",
                "|Column|Field|Kind of data|Why kept|Kept until|Who can read|",
                "| Column  | Field | Kind of data | Why kept | Kept until | Who can read |",
                "> | Column | Field | Kind of data | Why kept | Kept until | Who can read |",
                "| column | field | kind of data | why kept | kept until | who can read |"
            })
    void GivenAHeaderWrittenOtherwise_WhenParsed_ThenItIsRefusedNamingTheLine(String header) {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(
                        List.of(DataInventory.HEADER, SEPARATOR, PHONE_ROW, "", header, SEPARATOR, NAME_ROW)))
                .withMessageContaining("line 5")
                .withMessageContaining("under another header");
    }

    /** A row indented inside a table would end the table early, and the rows after it be skipped. */
    @Test
    void GivenAnIndentedRowInsideATable_WhenParsed_ThenItIsRefusedNamingTheLine() {
        assertThatIllegalStateException()
                .isThrownBy(
                        () -> DataInventory.parse(List.of(DataInventory.HEADER, SEPARATOR, PHONE_ROW, "  " + NAME_ROW)))
                .withMessageContaining("line 4")
                .withMessageContaining("indented inside a table");
    }

    /** A blank line or a sentence ends a table, so a row after it belongs to none and would go unread. */
    @ParameterizedTest
    @ValueSource(strings = {"", "A sentence between the rows."})
    void GivenAColumnsRowCutOffFromItsTable_WhenParsed_ThenItIsRefusedNamingTheLine(String between) {
        assertThatIllegalStateException()
                .isThrownBy(() ->
                        DataInventory.parse(List.of(DataInventory.HEADER, SEPARATOR, PHONE_ROW, between, NAME_ROW)))
                .withMessageContaining("line 5")
                .withMessageContaining("outside a table of personal columns");
    }

    @Test
    void GivenAFieldThatIsNoPath_WhenParsed_ThenItIsRefused() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(
                        DataInventory.HEADER,
                        SEPARATOR,
                        "| `orders.customer.phone` | `Customer` | Phone number | FR-59 | NFR-184 | Admin |")))
                .withMessageContaining("code quotes");
    }

    @Test
    void GivenNoTableOfPersonalColumns_WhenParsed_ThenItIsRefused() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of("| Service | Used for |", "|---|---|")))
                .withMessageContaining(DataInventory.HEADER);
    }

    @Test
    void GivenAColumnListedTwice_WhenParsed_ThenItIsRefusedNamingTheColumn() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(DataInventory.HEADER, SEPARATOR, PHONE_ROW, PHONE_ROW)))
                .withMessageContaining("orders.customer.phone");
    }

    @Test
    void GivenARowWithACellMissing_WhenParsed_ThenItIsRefusedNamingItsLine() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(
                        DataInventory.HEADER,
                        SEPARATOR,
                        "| `orders.customer.phone` | `Customer.phone` | Phone number | FR-59 | NFR-184 |")))
                .withMessageContaining("line 3");
    }

    @Test
    void GivenAColumnOutsideCodeQuotes_WhenParsed_ThenItIsRefused() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(
                        DataInventory.HEADER,
                        SEPARATOR,
                        "| orders.customer.phone | `Customer.phone` | Phone number | FR-59 | NFR-184 | Admin |")))
                .withMessageContaining("code quotes");
    }

    @Test
    void GivenAnEmptyCell_WhenParsed_ThenItIsRefused() {
        assertThatIllegalStateException()
                .isThrownBy(() -> DataInventory.parse(List.of(
                        DataInventory.HEADER,
                        SEPARATOR,
                        "| `orders.customer.phone` | `Customer.phone` | Phone number |  | NFR-184 | Admin |")))
                .withMessageContaining("cell 4 is empty");
    }
}
