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
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The row parser's specification (FR-203, FR-205, ADR-086, ADR-102, ADR-172): each field goes
 * through its domain factory, every field's refusal is kept with its column in column order, a row
 * whose cells don't line up with the header is rejected by its number, and Table A.1's rows parse.
 */
class ImportRowParserTest {

    /** A header for the width tests, which use the file reader since it counts a row's cells. */
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";

    /** A zero-width space: {@code strip} leaves it, but a name or address trims it to empty (ADR-111). */
    private static final String INVISIBLE = "\u200B";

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

    /** The row ADR-228 starts from: each time reads, but the window ends before it starts. */
    @Test
    void GivenAWindowThatEndsBeforeItStarts_WhenParsed_ThenEveryCellsTextIsKeptTheTwoTimesIncluded() {
        Map<ImportColumn, String> cells = validCells();
        cells.put(WINDOW_START, "10:00");
        cells.put(WINDOW_END, "09:00");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 12, 12));

        assertThat(textsOf(parsed)).isEqualTo(cells);
    }

    @Test
    void GivenACellThatCanNotBeRead_WhenParsed_ThenItsTextIsKeptAsWritten() {
        ImportRow parsed = parser.parse(rowWith(WEIGHT_KG, " 12 kg "));

        assertThat(textsOf(parsed)).containsEntry(WEIGHT_KG, "12 kg").containsKey(ADDRESS);
    }

    /** Text no stored value could be: past its cap, or with a forbidden character. */
    @ParameterizedTest
    @MethodSource("textsNoValueHolds")
    void GivenACellPastItsCapOrWithAForbiddenCharacter_WhenParsed_ThenItsWholeTextIsKept(
            ImportColumn column, String text) {
        ImportRow parsed = parser.parse(rowWith(column, text));

        assertThat(textsOf(parsed)).containsEntry(column, text);
    }

    static Stream<Arguments> textsNoValueHolds() {
        return Stream.of(
                Arguments.of(ADDRESS, "הרצל 5 ".repeat(100) + "באר שבע"),
                Arguments.of(ADDRESS, "הרצל \u202E5, באר שבע"),
                Arguments.of(CUSTOMER_NAME, "דנה\u0007לוי"));
    }

    @Test
    void GivenABlankCellInAnUnreadableRow_WhenParsed_ThenItHasNoText() {
        ImportRow parsed = parser.parse(rowWith(ADDRESS, "   "));

        assertThat(textsOf(parsed)).doesNotContainKey(ADDRESS).containsKey(CUSTOMER_NAME);
    }

    @Test
    void GivenABlankPriority_WhenParsed_ThenItIsThree() {
        ImportRow parsed = parser.parse(rowWith(PRIORITY, ""));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().priority()).isEqualTo(Priority.of(3)));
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
    void GivenAWindowEndWithoutAStart_WhenParsed_ThenFieldMissingWindowStart() {
        ImportRow parsed = parser.parse(rowWith(WINDOW_START, ""));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldMissing(WINDOW_START)));
    }

    @Test
    void GivenAnUnreadableStartAndNoEnd_WhenParsed_ThenBothFieldErrorsAreKept() {
        Map<ImportColumn, String> cells = validCells();
        cells.put(WINDOW_START, "8am");
        cells.put(WINDOW_END, "");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 12, 12));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(new FieldUnreadable(WINDOW_START), new FieldMissing(WINDOW_END)));
    }

    @Test
    void GivenAMissingStartAndAnUnreadableEnd_WhenParsed_ThenBothErrorsAreInColumnOrder() {
        Map<ImportColumn, String> cells = validCells();
        cells.put(WINDOW_START, "");
        cells.put(WINDOW_END, "late");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 12, 12));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(new FieldMissing(WINDOW_START), new FieldUnreadable(WINDOW_END)));
    }

    @Test
    void GivenASkippedHourEndTime_WhenParsed_ThenFieldRefusedOnWindowEndNotStart() {
        Map<ImportColumn, String> cells = validCells();
        // 26 March 2027 springs forward: 02:00 to 02:59 does not exist in Israel (ADR-088).
        cells.put(DATE, "26/03/2027");
        cells.put(WINDOW_START, "01:30");
        cells.put(WINDOW_END, "02:30");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 12, 12));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(new FieldRefused(WINDOW_END, FieldRefusal.NONEXISTENT_LOCAL_TIME)));
    }

    @Test
    void GivenAnEndTimeOf2400_WhenParsed_ThenFieldUnreadable() {
        ImportRow parsed = parser.parse(rowWith(WINDOW_END, "24:00"));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldUnreadable(WINDOW_END)));
    }

    @Test
    void GivenAWeightOfAMillionDigits_WhenParsed_ThenFieldUnreadable() {
        ImportRow parsed = parser.parse(rowWith(WEIGHT_KG, "9".repeat(1_000_000)));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldUnreadable(WEIGHT_KG)));
    }

    @Test
    void GivenTwoBadFieldsInOneRow_WhenParsed_ThenBothErrorsAreKeptInColumnOrder() {
        Map<ImportColumn, String> cells = validCells();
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

    @ParameterizedTest
    @CsvSource({"address,ADDRESS", "date,DATE", "weight_kg,WEIGHT_KG", "volume_l,VOLUME_L"})
    void GivenARequiredColumnBlank_WhenParsed_ThenFieldMissingNamesIt(String label, ImportColumn column) {
        ImportRow parsed = parser.parse(rowWith(column, "   "));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldMissing(column)));
    }

    @ParameterizedTest
    @CsvSource({
        "date,31/02/2026", // a day that does not exist, refused by the strict date format
        "date,2026-11-10", // the ISO form, not Table A.1's d/M/uuuu
        "window_start,8am", // not H:mm
        "weight_kg,ten", // not a number
        "service_min,0.01" // a fraction of a minute is not whole seconds (ArithmeticException)
    })
    void GivenAnUnreadableValue_WhenParsed_ThenFieldUnreadableNamesTheColumn(String label, String value) {
        ImportColumn column = ImportColumn.valueOf(label.toUpperCase(java.util.Locale.ROOT));
        ImportRow parsed = parser.parse(rowWith(column, value));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).contains(new FieldUnreadable(column)));
    }

    @ParameterizedTest
    @CsvSource({"yes,true", "YES,true", "כן,true", "no,false", "לא,false", "'',false"})
    void GivenADoorValue_WhenParsed_ThenLeaveAtDoorFollowsIt(String door, boolean expected) {
        ImportRow parsed = parser.parse(rowWith(LEAVE_AT_DOOR, door));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().leaveAtDoor()).isEqualTo(expected));
    }

    @Test
    void GivenADoorValueThatIsNeitherYesNorNo_WhenParsed_ThenFieldUnreadable() {
        ImportRow parsed = parser.parse(rowWith(LEAVE_AT_DOOR, "maybe"));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new FieldUnreadable(LEAVE_AT_DOOR)));
    }

    @Test
    void GivenRowsAtDifferentNumbers_WhenParsed_ThenEachKeepsItsOwnNumber() {
        ImportRow fourth = parser.parse(new RawRow(RowNumber.of(4), validCells(), 12, 12));
        ImportRow seventh = parser.parse(new RawRow(RowNumber.of(7), validCells(), 12, 12));

        assertThat(fourth.number()).isEqualTo(RowNumber.of(4));
        assertThat(seventh.number()).isEqualTo(RowNumber.of(7));
    }

    @Test
    void GivenEveryOptionalColumnFilled_WhenParsed_ThenEachIsKept() {
        Map<ImportColumn, String> cells = validCells();
        cells.put(ImportColumn.RECIPIENT_NAME, "מרים כהן");
        cells.put(ImportColumn.RECIPIENT_PHONE, "052-345-6789");
        cells.put(ImportColumn.FLOOR, "3");
        cells.put(ImportColumn.APARTMENT, "12");
        cells.put(ImportColumn.ENTRANCE_CODE, "1234");
        cells.put(ImportColumn.DELIVERY_NOTE, "להשאיר אצל השכן");

        ImportRow parsed = parser.parse(new RawRow(RowNumber.of(2), cells, 18, 18));

        assertThat(parsed).isInstanceOfSatisfying(ImportRow.Parsed.class, row -> {
            assertThat(row.line().order().recipient().name()).isPresent();
            assertThat(row.line().order().recipient().phone()).isPresent();
            assertThat(row.line().order().access().floor()).isPresent();
            assertThat(row.line().order().access().apartment()).isPresent();
            assertThat(row.line().order().access().entranceCode()).isPresent();
            assertThat(row.line().order().note()).isPresent();
        });
    }

    static Stream<Arguments> fieldRefusals() {
        return Stream.of(
                refusalCase(ADDRESS, INVISIBLE, new FieldRefused(ADDRESS, FieldRefusal.BLANK_ADDRESS)),
                refusalCase(CUSTOMER_NAME, INVISIBLE, new FieldRefused(CUSTOMER_NAME, FieldRefusal.BLANK_CONTACT_NAME)),
                refusalCase(PHONE, "123", new FieldRefused(PHONE, FieldRefusal.INVALID_PHONE_NUMBER)),
                refusalCase(
                        ImportColumn.REFERENCE,
                        "R".repeat(300),
                        new FieldRefused(ImportColumn.REFERENCE, FieldRefusal.TEXT_TOO_LONG)),
                refusalCase(
                        ImportColumn.REFERENCE,
                        "R\u0007",
                        new FieldRefused(ImportColumn.REFERENCE, FieldRefusal.TEXT_HAS_FORBIDDEN_CHARACTERS)),
                refusalCase(DATE, "01/01/0000", new FieldRefused(DATE, FieldRefusal.DATE_OUT_OF_RANGE)),
                windowRefusalCase(
                        "12:00",
                        "08:00",
                        "10/11/2026",
                        new FieldRefused(WINDOW_START, FieldRefusal.INVALID_TIME_WINDOW)),
                windowRefusalCase(
                        "02:30",
                        "10:00",
                        "26/03/2027",
                        new FieldRefused(WINDOW_START, FieldRefusal.NONEXISTENT_LOCAL_TIME)),
                refusalCase(WEIGHT_KG, "0", new FieldRefused(WEIGHT_KG, FieldRefusal.NON_POSITIVE_QUANTITY)),
                refusalCase(WEIGHT_KG, "1.234", new FieldRefused(WEIGHT_KG, FieldRefusal.QUANTITY_OUT_OF_RANGE)),
                refusalCase(PRIORITY, "9", new FieldRefused(PRIORITY, FieldRefusal.PRIORITY_OUT_OF_RANGE)),
                refusalCase(SERVICE_MIN, "0", new FieldRefused(SERVICE_MIN, FieldRefusal.NON_POSITIVE_SERVICE_TIME)),
                refusalCase(SERVICE_MIN, "1441", new FieldRefused(SERVICE_MIN, FieldRefusal.SERVICE_TIME_TOO_LONG)));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("fieldRefusals")
    void GivenAValueItsRuleRefuses_WhenParsed_ThenFieldRefusedNamesTheColumnAndRule(RawRow row, FieldRefused expected) {
        assertThat(parser.parse(row))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        unreadable -> assertThat(unreadable.fieldErrors()).containsExactly(expected));
    }

    @Test
    void GivenARowWithAServiceTimeOfADay_WhenParsed_ThenItIsKept() {
        assertThat(parser.parse(rowWith(SERVICE_MIN, "1440")))
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().serviceTime()).contains(ServiceTime.ofSeconds(86_400)));
    }

    /**
     * No contract checks a file's cells, so the domain alone refuses a service time over a day
     * (BR-140).
     */
    @Test
    void GivenARowWithAServiceTimeOverADay_WhenParsed_ThenItsColumnIsRefused() {
        assertThat(parser.parse(rowWith(SERVICE_MIN, "2147483647")))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors())
                                .containsExactly(new FieldRefused(SERVICE_MIN, FieldRefusal.SERVICE_TIME_TOO_LONG)));
    }

    @Test
    void GivenTheFieldRefusalCases_WhenGathered_ThenTheyCoverEveryFieldRefusal() {
        Set<FieldRefusal> covered = fieldRefusals()
                .map(arguments -> ((FieldRefused) arguments.get()[1]).refusal())
                .collect(java.util.stream.Collectors.toCollection(() -> EnumSet.noneOf(FieldRefusal.class)));

        assertThat(covered).isEqualTo(EnumSet.allOf(FieldRefusal.class));
    }

    @Test
    void GivenTableA1sFourRows_WhenParsed_ThenEveryRowIsParsedWithItsFieldsAndNumber() {
        List<ImportRow> parsed = tableA1Rows().stream().map(parser::parse).toList();

        assertThat(parsed).hasSize(4).allMatch(ImportRow.Parsed.class::isInstance);
        assertThat(parsed.stream().map(ImportRow::number))
                .containsExactly(RowNumber.of(2), RowNumber.of(3), RowNumber.of(4), RowNumber.of(5));

        DeliveryDate date = DeliveryDate.of(LocalDate.of(2026, 11, 10));
        assertThat(parsed.getFirst()).isInstanceOfSatisfying(ImportRow.Parsed.class, row -> {
            assertThat(row.line().date()).isEqualTo(date);
            assertThat(row.line().order().window())
                    .contains(TimeWindow.on(date, LocalTime.of(8, 0), LocalTime.of(12, 0)));
            assertThat(row.line().order().weight()).isEqualTo(Weight.kilograms(new BigDecimal("12.5")));
            assertThat(row.line().order().volume()).isEqualTo(Volume.litres(new BigDecimal("30")));
            assertThat(row.line().order().serviceTime()).contains(ServiceTime.ofSeconds(900));
            assertThat(row.line().order().priority()).isEqualTo(Priority.of(3));
            assertThat(row.line().order().leaveAtDoor()).isFalse();
            assertThat(row.line().order().reference())
                    .contains(ExternalReference.of("R-1001").orElseThrow());
        });
    }

    /** The demo's bad row is spreadsheet row 15, its priority written as 7, and the only one. */
    @Test
    void GivenTheDemoFile_WhenParsed_ThenRow15AloneIsRefusedForItsPriority() {
        List<ImportRow> rows =
                rowsOf("/import/demo-day.csv").stream().map(parser::parse).toList();

        assertThat(rows).hasSize(60);
        assertThat(rows)
                .filteredOn(row -> !(row instanceof ImportRow.Parsed))
                .singleElement()
                .isInstanceOfSatisfying(ImportRow.Unreadable.class, bad -> {
                    assertThat(bad.number()).isEqualTo(RowNumber.of(15));
                    assertThat(bad.fieldErrors())
                            .containsExactly(new FieldRefused(PRIORITY, FieldRefusal.PRIORITY_OUT_OF_RANGE));
                });
        List<ImportRow.Parsed> parsed = rows.stream()
                .filter(ImportRow.Parsed.class::isInstance)
                .map(ImportRow.Parsed.class::cast)
                .toList();
        assertThat(parsed.stream().map(row -> row.line().order()))
                .allSatisfy(order -> {
                    assertThat(order.window()).isPresent();
                    assertThat(order.reference()).isPresent();
                    assertThat(order.leaveAtDoor()).isFalse();
                })
                .extracting(order -> order.priority())
                .filteredOn(Priority.of(3)::equals)
                .as("37 rows of priority 3 and 4 blank ones, which mean 3 (BR-53)")
                .hasSize(41);
        assertThat(parsed.stream().map(row -> row.line().date()).distinct()).hasSize(1);
    }

    @Test
    void GivenADayAbove12_WhenParsed_ThenTheDateIsReadDayFirst() {
        ImportRow parsed = parser.parse(rowWith(DATE, "25/11/2026"));

        assertThat(parsed)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().date()).isEqualTo(DeliveryDate.of(LocalDate.of(2026, 11, 25))));
    }

    @Test
    void GivenTableA1sThirdRowWithDoorYes_WhenParsed_ThenLeaveAtDoorIsTrue() {
        ImportRow third = parser.parse(tableA1Rows().get(2));

        assertThat(third)
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        row -> assertThat(row.line().order().leaveAtDoor()).isTrue());
    }

    @Test
    void GivenARowWithFewerCellsThanTheHeader_WhenParsed_ThenUnreadableWithOneWidthError() {
        RawRow shortRow = onlyRow(HEADER + "\n" + "Cohen,Herzl 5,0501234567");

        assertThat(shortRow.widthMatchesHeader()).isFalse();
        assertThat(parser.parse(shortRow))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new RowWidthMismatch(3, 12)));
        assertThat(textsOf(parser.parse(shortRow)))
                .as("its cells may have shifted from their columns")
                .isEmpty();
    }

    @Test
    void GivenARowWithAFilledCellPastTheHeader_WhenParsed_ThenUnreadableWithOneWidthError() {
        RawRow wideRow = onlyRow(HEADER + "\n" + validLine() + ",extra");

        assertThat(wideRow.widthMatchesHeader()).isFalse();
        assertThat(parser.parse(wideRow))
                .isInstanceOfSatisfying(
                        ImportRow.Unreadable.class,
                        row -> assertThat(row.fieldErrors()).containsExactly(new RowWidthMismatch(13, 12)));
        assertThat(textsOf(parser.parse(wideRow))).isEmpty();
    }

    private static Arguments refusalCase(ImportColumn column, String value, FieldRefused expected) {
        return Arguments.of(rowWith(column, value), expected);
    }

    private static Arguments windowRefusalCase(String start, String end, String date, FieldRefused expected) {
        Map<ImportColumn, String> cells = validCells();
        cells.put(WINDOW_START, start);
        cells.put(WINDOW_END, end);
        cells.put(DATE, date);
        return Arguments.of(new RawRow(RowNumber.of(2), cells, 12, 12), expected);
    }

    /** The texts an unreadable row keeps to show, by column. */
    private static Map<ImportColumn, String> textsOf(ImportRow row) {
        assertThat(row).isInstanceOf(ImportRow.Unreadable.class);
        return ((ImportRow.Unreadable) row).cellTexts().byColumn();
    }

    private static RawRow rowWith(ImportColumn column, String value) {
        Map<ImportColumn, String> cells = validCells();
        cells.put(column, value);
        return new RawRow(RowNumber.of(2), cells, 12, 12);
    }

    private static Map<ImportColumn, String> validCells() {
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
        return "Cohen,Herzl 5,052-345-6780,10/11/2026,08:00,12:00,10,20,15,3,no,R1";
    }

    /** The single row of a two-line CSV, read through the file reader so its cell count is set. */
    private static RawRow onlyRow(String csv) {
        OrderFileReadResult result = new OrderFileReader().read(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return ((OrderFileReadResult.Read) result).rows().getFirst();
    }

    private static List<RawRow> tableA1Rows() {
        return rowsOf("/import/table-a1.csv");
    }

    private static List<RawRow> rowsOf(String name) {
        byte[] bytes;
        try (var file = ImportRowParserTest.class.getResourceAsStream(name)) {
            bytes = java.util.Objects.requireNonNull(file, name + " is on the test classpath")
                    .readAllBytes();
        } catch (java.io.IOException e) {
            throw new AssertionError(name + " could not be read", e);
        }
        OrderFileReadResult result = new OrderFileReader().read(bytes);
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return ((OrderFileReadResult.Read) result).rows();
    }
}
