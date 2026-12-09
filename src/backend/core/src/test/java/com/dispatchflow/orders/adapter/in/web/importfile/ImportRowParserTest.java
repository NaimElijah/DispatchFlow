package com.dispatchflow.orders.adapter.in.web.importfile;

import static com.dispatchflow.orders.domain.ImportColumn.ADDRESS;
import static com.dispatchflow.orders.domain.ImportColumn.CUSTOMER_NAME;
import static com.dispatchflow.orders.domain.ImportColumn.DATE;
import static com.dispatchflow.orders.domain.ImportColumn.LEAVE_AT_DOOR;
import static com.dispatchflow.orders.domain.ImportColumn.PHONE;
import static com.dispatchflow.orders.domain.ImportColumn.PRIORITY;
import static com.dispatchflow.orders.domain.ImportColumn.SERVICE_MIN;
import static com.dispatchflow.orders.domain.ImportColumn.VOLUME_L;
import static com.dispatchflow.orders.domain.ImportColumn.WEIGHT_KG;
import static com.dispatchflow.orders.domain.ImportColumn.WINDOW_END;
import static com.dispatchflow.orders.domain.ImportColumn.WINDOW_START;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.FieldRefusal;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.OrdersError.FieldMissing;
import com.dispatchflow.orders.domain.OrdersError.FieldRefused;
import com.dispatchflow.orders.domain.OrdersError.FieldUnreadable;
import com.dispatchflow.orders.domain.OrdersError.RowWidthMismatch;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.shared.Priority;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The row parser's specification (FR-203, FR-205, ADR-086, ADR-102, ADR-172): each field goes
 * through its domain factory, every field's refusal is kept with its column in column order, a row
 * whose cells don't line up with the header is rejected by its number, and Table A.1's rows parse.
 */
class ImportRowParserTest {

    /** A header for reading the width tests through #141's reader, which sets the width flag. */
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";

    private final ImportRowParser parser = new ImportRowParser();

    @Test
    void GivenAWeightWithThreeDecimals_WhenParsed_ThenUnreadableWithQuantityOutOfRange() {
        ImportRow parsed = parser.parse(rowWith(WEIGHT_KG, "1.234"));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(new FieldRefused(WEIGHT_KG, FieldRefusal.QUANTITY_OUT_OF_RANGE)));
    }

    @Test
    void GivenABlankPriority_WhenParsed_ThenItIsThree() {
        ImportRow parsed = parser.parse(rowWith(PRIORITY, ""));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().priority()).isEqualTo(Priority.byDefault()));
    }

    @Test
    void GivenAWindowStartWithoutAnEnd_WhenParsed_ThenUnreadable() {
        ImportRow parsed = parser.parse(rowWith(WINDOW_END, ""));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldMissing(WINDOW_END)));
    }

    @Test
    void GivenTwoBadFieldsInOneRow_WhenParsed_ThenBothErrorsAreKeptInColumnOrder() {
        Map<ImportColumn, String> cells = valid();
        cells.put(WEIGHT_KG, "1.234");
        cells.put(PRIORITY, "high");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 12, 12));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(
                                        new FieldRefused(WEIGHT_KG, FieldRefusal.QUANTITY_OUT_OF_RANGE),
                                        new FieldUnreadable(PRIORITY)));
    }

    @Test
    void GivenARowWithFewerCellsThanTheHeader_WhenParsed_ThenUnreadableWithOneWidthError() {
        RawRow shortRow = onlyRow(HEADER + "\n" + "Cohen,Herzl 5,0501234567");

        assertThat(shortRow.widthMatchesHeader()).isFalse();
        assertThat(parser.parse(shortRow))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new RowWidthMismatch(3, 12)));
    }

    @Test
    void GivenARowWithAFilledCellPastTheHeader_WhenParsed_ThenUnreadableWithOneWidthError() {
        RawRow wideRow = onlyRow(HEADER + "\n" + validLine() + ",extra");

        assertThat(wideRow.widthMatchesHeader()).isFalse();
        assertThat(parser.parse(wideRow))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new RowWidthMismatch(13, 12)));
    }

    @Test
    void GivenTableA1sFourRows_WhenParsed_ThenEveryRowIsParsedWithItsFields() {
        List<ImportRow> parsed = tableA1Rows().stream().map(parser::parse).toList();

        assertThat(parsed).hasSize(4).allMatch(ImportRow.Parsed.class::isInstance);
        assertThat(parsed.getFirst())
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().reference())
                                .contains(ExternalReference.of("R-1001").orElseThrow()));
    }

    @Test
    void GivenTableA1sThirdRowWithDoorYes_WhenParsed_ThenLeaveAtDoorIsTrue() {
        ImportRow third = parser.parse(tableA1Rows().get(2));

        assertThat(third)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().leaveAtDoor()).isTrue());
    }

    private static RawRow rowWith(ImportColumn column, String value) {
        Map<ImportColumn, String> cells = valid();
        cells.put(column, value);
        return new RawRow(RowNumber.of(2), cells, 12, 12);
    }

    private static Map<ImportColumn, String> valid() {
        Map<ImportColumn, String> cells = new EnumMap<>(ImportColumn.class);
        cells.put(CUSTOMER_NAME, "דני כהן");
        cells.put(ADDRESS, "שדרות רגר 1, באר שבע");
        cells.put(PHONE, "052-345-6780");
        cells.put(DATE, "10/11/2026");
        cells.put(WINDOW_START, "08:00");
        cells.put(WINDOW_END, "12:00");
        cells.put(WEIGHT_KG, "10");
        cells.put(VOLUME_L, "20");
        cells.put(SERVICE_MIN, "15");
        cells.put(PRIORITY, "3");
        cells.put(LEAVE_AT_DOOR, "no");
        cells.put(ImportColumn.REFERENCE, "R1");
        return cells;
    }

    private static String validLine() {
        return "Cohen,Herzl 5,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";
    }

    /** The single row of a two-line CSV, read through #141's reader so its width flag is set. */
    private static RawRow onlyRow(String csv) {
        OrderFileReadResult result = new OrderFileReader().read(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return ((OrderFileReadResult.Read) result).rows().getFirst();
    }

    private static List<RawRow> tableA1Rows() {
        byte[] bytes;
        try (var file = ImportRowParserTest.class.getResourceAsStream("/import/table-a1.csv")) {
            bytes = java.util.Objects.requireNonNull(file, "the Table A.1 test file is on the classpath")
                    .readAllBytes();
        } catch (java.io.IOException e) {
            throw new AssertionError("the Table A.1 test file could not be read", e);
        }
        OrderFileReadResult result = new OrderFileReader().read(bytes);
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return ((OrderFileReadResult.Read) result).rows();
    }
}
