package com.dispatchflow.orders.adapter.in.web.importfile;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.ImportColumn;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The file reader's specification (FR-209, FR-309, FR-314, FR-412, FR-415, FR-416, FR-418, NFR-37,
 * NFR-287, ADR-086, ADR-172): it reads Table A.1's rows, numbers them as a spreadsheet does, skips
 * empty rows, carries each row's cell count, refuses a bad file with its reason, and quotes no cell's
 * text in a refusal.
 */
class OrderFileReaderTest {

    /** The twelve mandatory columns, canonical, in their declared order. */
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";

    /** A data row aligned to {@link #HEADER}, a distinct value in each column. */
    private static final String ROW = "Cohen,Herzl 5,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

    private final OrderFileReader reader = new OrderFileReader();

    // --- the byte checks, in ADR-086's order (NFR-37, FR-314, FR-209) ---

    @Test
    void GivenAUtf8FileWithAByteOrderMark_WhenRead_ThenTheFirstHeaderIsCustomerName() {
        OrderFileReadResult.Read read = read(withUtf8Bom(HEADER + "\n" + ROW));

        assertThat(read.encoding().name()).isEqualTo("UTF_8");
        assertThat(read.rows())
                .singleElement()
                .satisfies(
                        row -> assertThat(row.value(ImportColumn.CUSTOMER_NAME)).contains("Cohen"));
    }

    @Test
    void GivenAUtf16ByteOrderMark_WhenRead_ThenRefused() {
        assertRefused(bytes(0xFF, 0xFE, 0xD0, 0x05), FileRefusal.Reason.FORBIDDEN_BYTES);
    }

    @Test
    void GivenAUtf16BigEndianByteOrderMark_WhenRead_ThenRefused() {
        assertRefused(bytes(0xFE, 0xFF, 0x05, 0xD0), FileRefusal.Reason.FORBIDDEN_BYTES);
    }

    @Test
    void GivenANulByte_WhenRead_ThenRefused() {
        assertRefused(bytes('c', 's', 'v', 0, 'd'), FileRefusal.Reason.FORBIDDEN_BYTES);
    }

    @Test
    void GivenWindows1255Hebrew_WhenRead_ThenRefusedAsNotUtf8() {
        assertRefused(bytes(0xE0, 0xE1, 0xE2), FileRefusal.Reason.NOT_UTF8);
    }

    @Test
    void GivenAZipFile_WhenRead_ThenRefusedAsAWorkbook() {
        assertRefused(bytes(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00), FileRefusal.Reason.WORKBOOK);
    }

    // --- the size limit (NFR-37), first and at the boundary ---

    @Test
    void GivenAValidFileOfExactlyTheLimit_WhenRead_ThenItIsRead() {
        assertThat(reader.read(filePaddedTo(5 * 1024 * 1024))).isInstanceOf(OrderFileReadResult.Read.class);
    }

    @Test
    void GivenAFileOneByteOverTheLimit_WhenRead_ThenRefusedAsTooLarge() {
        assertRefused(filePaddedTo(5 * 1024 * 1024 + 1), FileRefusal.Reason.TOO_LARGE);
    }

    @Test
    void GivenAWorkbookOverTheLimit_WhenRead_ThenRefusedAsTooLargeNotAsAWorkbook() {
        byte[] workbook = new byte[5 * 1024 * 1024 + 1];
        workbook[0] = 0x50;
        workbook[1] = 0x4B;
        workbook[2] = 0x03;
        workbook[3] = 0x04;

        assertRefused(workbook, FileRefusal.Reason.TOO_LARGE);
    }

    @Test
    void GivenAFileWithAByteOrderMark_WhenRead_ThenTheHashIsTheSha256OfEveryByteInHex() {
        OrderFileReadResult.Read read = read(withUtf8Bom(HEADER + "\n" + ROW));

        assertThat(read.hash().value()).isEqualTo("cbf0fb07e975734d043ac342ea8a667812798a0a211caefc0c88becfa10e0e4b");
    }

    // --- the header (FR-309) ---

    @Test
    void GivenHebrewHeaders_WhenRead_ThenEachMapsToItsColumn() {
        String hebrew = "שם לקוח,כתובת,טלפון,תאריך חלוקה,חלון פתיחה,חלון סגירה,"
                + "משקל,נפח,זמן שירות,עדיפות,השארה ליד הדלת,אסמכתא";

        RawRow row = read(utf8(hebrew + "\n" + ROW)).rows().getFirst();
        assertThat(row.values().keySet()).containsExactlyInAnyOrderElementsOf(mandatoryColumns());
        assertThat(row.value(ImportColumn.WINDOW_START)).contains("08:00");
        assertThat(row.value(ImportColumn.WINDOW_END)).contains("12:00");
    }

    @Test
    void GivenTableA1sHeaderLine_WhenRead_ThenEachOfItsTwelveHeadersMapsToItsColumn() {
        String tableA1 = "ref,name,address,phone,date,from,to,kg,litres,min,pri,door";
        String row = "R1,Cohen,Herzl 5,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no";

        RawRow read = read(utf8(tableA1 + "\n" + row)).rows().getFirst();
        assertThat(read.values().keySet()).containsExactlyInAnyOrderElementsOf(mandatoryColumns());
        assertThat(read.value(ImportColumn.REFERENCE)).contains("R1");
        assertThat(read.value(ImportColumn.WINDOW_START)).contains("08:00");
        assertThat(read.value(ImportColumn.WINDOW_END)).contains("12:00");
        assertThat(read.value(ImportColumn.WEIGHT_KG)).contains("10");
        assertThat(read.value(ImportColumn.VOLUME_L)).contains("20");
    }

    static Stream<Arguments> acceptedHeaderNames() {
        return Stream.of(
                        headers("customer_name", "name", "שם לקוח")
                                .map(n -> Arguments.of(n, ImportColumn.CUSTOMER_NAME)),
                        headers("address", "כתובת").map(n -> Arguments.of(n, ImportColumn.ADDRESS)),
                        headers("phone", "טלפון").map(n -> Arguments.of(n, ImportColumn.PHONE)),
                        headers("date", "תאריך חלוקה", "תאריך").map(n -> Arguments.of(n, ImportColumn.DATE)),
                        headers("window_start", "from", "חלון פתיחה")
                                .map(n -> Arguments.of(n, ImportColumn.WINDOW_START)),
                        headers("window_end", "to", "חלון סגירה").map(n -> Arguments.of(n, ImportColumn.WINDOW_END)),
                        headers("weight_kg", "kg", "משקל").map(n -> Arguments.of(n, ImportColumn.WEIGHT_KG)),
                        headers("volume_l", "litres", "נפח").map(n -> Arguments.of(n, ImportColumn.VOLUME_L)),
                        headers("service_min", "min", "זמן שירות").map(n -> Arguments.of(n, ImportColumn.SERVICE_MIN)),
                        headers("priority", "pri", "עדיפות").map(n -> Arguments.of(n, ImportColumn.PRIORITY)),
                        headers("leave_at_door", "door", "השארה ליד הדלת", "השאר בדלת")
                                .map(n -> Arguments.of(n, ImportColumn.LEAVE_AT_DOOR)),
                        headers("reference", "ref", "אסמכתא").map(n -> Arguments.of(n, ImportColumn.REFERENCE)),
                        headers("delivery_note", "הערה").map(n -> Arguments.of(n, ImportColumn.DELIVERY_NOTE)),
                        headers("floor", "קומה").map(n -> Arguments.of(n, ImportColumn.FLOOR)),
                        headers("apartment", "דירה").map(n -> Arguments.of(n, ImportColumn.APARTMENT)),
                        headers("entrance_code", "קוד כניסה").map(n -> Arguments.of(n, ImportColumn.ENTRANCE_CODE)),
                        headers("recipient_name", "שם נמען").map(n -> Arguments.of(n, ImportColumn.RECIPIENT_NAME)),
                        headers("recipient_phone", "טלפון נמען")
                                .map(n -> Arguments.of(n, ImportColumn.RECIPIENT_PHONE)))
                .flatMap(s -> s);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("acceptedHeaderNames")
    void GivenEachAcceptedHeaderName_WhenRead_ThenItsCellLandsInItsColumn(String alias, ImportColumn column) {
        String header = Arrays.stream(ImportColumn.values())
                .map(c -> c == column ? alias : c.columnName())
                .collect(Collectors.joining(","));
        String row =
                Arrays.stream(ImportColumn.values()).map(c -> "v" + c.ordinal()).collect(Collectors.joining(","));

        RawRow read = read(utf8(header + "\n" + row)).rows().getFirst();
        assertThat(read.value(column)).contains("v" + column.ordinal());
    }

    @Test
    void GivenAFileWithOnlyTableA1sTwelveColumns_WhenRead_ThenItIsReadWithoutTheSixOptionalOnes() {
        RawRow read = read(utf8(HEADER + "\n" + ROW)).rows().getFirst();

        assertThat(read.values().keySet())
                .hasSize(12)
                .doesNotContain(
                        ImportColumn.DELIVERY_NOTE,
                        ImportColumn.FLOOR,
                        ImportColumn.APARTMENT,
                        ImportColumn.ENTRANCE_CODE,
                        ImportColumn.RECIPIENT_NAME,
                        ImportColumn.RECIPIENT_PHONE);
    }

    @Test
    void GivenAFileWhoseHeaderLacksPri_WhenRead_ThenRefusedNamingTheColumn() {
        String withoutPri = "ref,name,address,phone,date,from,to,kg,litres,min,door";

        FileRefusal refusal = refusalOf(utf8(withoutPri + "\n" + "x"));
        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MISSING_COLUMN);
        assertThat(refusal.params()).containsEntry("column", "PRIORITY");
    }

    static Stream<ImportColumn> mandatoryColumnsSource() {
        return mandatoryColumns().stream();
    }

    @ParameterizedTest(name = "missing {0}")
    @MethodSource("mandatoryColumnsSource")
    void GivenAHeaderMissingAMandatoryColumn_WhenRead_ThenMissingColumnNamingIt(ImportColumn dropped) {
        String header = mandatoryColumns().stream()
                .filter(column -> column != dropped)
                .map(ImportColumn::columnName)
                .collect(Collectors.joining(","));

        FileRefusal refusal = refusalOf(utf8(header + "\n" + "x"));
        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MISSING_COLUMN);
        assertThat(refusal.params()).containsEntry("column", dropped.name());
    }

    @Test
    void GivenOneColumnUnderTwoAliases_WhenRead_ThenRefusedAsRepeated() {
        String twice = "name,customer_name,address,phone,date,from,to,kg,litres,min,pri,door";

        FileRefusal refusal = refusalOf(utf8(twice + "\n" + "x"));
        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.REPEATED_COLUMN);
        assertThat(refusal.params()).containsEntry("column", "CUSTOMER_NAME");
    }

    @Test
    void GivenAnUnknownColumn_WhenRead_ThenRefusedNamingItsPositionOnly() {
        FileRefusal refusal = refusalOf(utf8(HEADER + ",surname\n" + ROW + ",x"));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.UNKNOWN_COLUMN);
        assertThat(refusal.params()).containsExactly(entry("position", 13));
    }

    @Test
    void GivenHeadersInUpperCaseWithSurroundingSpaces_WhenRead_ThenEachResolvesToItsColumn() {
        String shouting = "  CUSTOMER_NAME , ADDRESS , PHONE , DATE , WINDOW_START , WINDOW_END ,"
                + " WEIGHT_KG , VOLUME_L , SERVICE_MIN , PRIORITY , LEAVE_AT_DOOR , REFERENCE ";

        RawRow read = read(utf8(shouting + "\n" + ROW)).rows().getFirst();
        assertThat(read.values().keySet()).containsExactlyInAnyOrderElementsOf(mandatoryColumns());
    }

    @Test
    void GivenAHeaderWithTrailingEmptyCells_WhenRead_ThenTheFileIsRead() {
        OrderFileReadResult.Read read = read(utf8(HEADER + ",\n" + ROW));

        assertThat(read.rows())
                .singleElement()
                .satisfies(row -> assertThat(row.widthMatchesHeader()).isTrue());
    }

    // --- no header, empty files (FR-309, FR-415) ---

    @Test
    void GivenAnEmptyFirstLine_WhenRead_ThenRefusedAsHavingNoHeader() {
        assertRefused(utf8("\n" + HEADER + "\n" + ROW), FileRefusal.Reason.NO_HEADER);
    }

    @Test
    void GivenAFileWhoseFirstLineIsData_WhenRead_ThenRefusedAsHavingNoHeader() {
        assertRefused(utf8(ROW + "\n" + ROW), FileRefusal.Reason.NO_HEADER);
    }

    @Test
    void GivenAFileWithoutAHeaderWhoseFirstRowHoldsAnAlias_WhenRead_ThenTheRefusalQuotesNoCell() {
        FileRefusal refusal = refusalOf(utf8(ROW + ",השאר בדלת\n" + ROW));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.UNKNOWN_COLUMN);
        assertThat(refusal.params()).containsExactly(entry("position", 1));
    }

    @Test
    void GivenOnlyAHeader_WhenRead_ThenRefusedAsEmpty() {
        assertRefused(utf8(HEADER), FileRefusal.Reason.EMPTY);
    }

    @Test
    void GivenAnEmptyFile_WhenRead_ThenRefusedAsEmpty() {
        assertRefused(new byte[0], FileRefusal.Reason.EMPTY);
    }

    @Test
    void GivenOnlyAUtf8ByteOrderMark_WhenRead_ThenRefusedAsEmpty() {
        assertRefused(bytes(0xEF, 0xBB, 0xBF), FileRefusal.Reason.EMPTY);
    }

    @Test
    void GivenOnlyEmptyRowsAfterTheHeader_WhenRead_ThenRefusedAsEmpty() {
        assertRefused(utf8(HEADER + "\n\n\n"), FileRefusal.Reason.EMPTY);
    }

    @Test
    void GivenFiveMegabytesOfEmptyLines_WhenRead_ThenRefusedAsEmpty() {
        byte[] newlines = new byte[5 * 1024 * 1024];
        Arrays.fill(newlines, (byte) '\n');

        assertRefused(newlines, FileRefusal.Reason.EMPTY);
    }

    // --- rows, numbering, empty rows (FR-412, FR-415) ---

    @Test
    void GivenTableA1sFourRows_WhenRead_ThenEveryRowComesBack() {
        List<RawRow> rows = read(tableA1()).rows();

        assertThat(rows).hasSize(4);
        assertThat(rows.getFirst().value(ImportColumn.ADDRESS)).hasValue("שדרות רגר 1, באר שבע");
        assertThat(rows.getFirst().value(ImportColumn.PRIORITY)).hasValue("3");
    }

    @Test
    void GivenTableA1sFourRows_WhenRead_ThenTheyAreNumbered2To5() {
        assertThat(read(tableA1()).rows().stream().map(row -> row.number().value()))
                .containsExactly(2, 3, 4, 5);
    }

    @Test
    void GivenTheDemoFile_WhenRead_ThenEveryRowComesBack() {
        OrderFileReadResult.Read read = read(resource("/import/demo-day.csv"));

        assertThat(read.encoding().name()).isEqualTo("UTF_8");
        assertThat(read.rows()).hasSize(60);
        assertThat(read.rows().stream().map(row -> row.number().value()))
                .containsExactlyElementsOf(IntStream.rangeClosed(2, 61).boxed().toList());
        assertThat(read.rows())
                .allSatisfy(row -> assertThat(row.cellCount()).isEqualTo(row.headerWidth()))
                .allSatisfy(row -> assertThat(row.value(ImportColumn.ADDRESS)).isPresent())
                .allSatisfy(row -> assertThat(row.value(ImportColumn.REFERENCE)).isPresent());
    }

    @Test
    void GivenAnEmptyLineBetweenTwoRows_WhenRead_ThenTheRowBelowKeepsItsSpreadsheetNumber() {
        List<RawRow> rows = read(utf8(HEADER + "\n" + ROW + "\n\n" + ROW)).rows();

        assertThat(rows.stream().map(row -> row.number().value())).containsExactly(2, 4);
    }

    @Test
    void GivenARowOfOnlyCommas_WhenRead_ThenItIsSkippedAndTheNextRowKeepsItsNumber() {
        List<RawRow> rows = read(utf8(HEADER + "\n" + ",,,,,,,,,,,\n" + ROW)).rows();

        assertThat(rows)
                .singleElement()
                .satisfies(row -> assertThat(row.number().value()).isEqualTo(3));
    }

    @Test
    void GivenARowOfOnlySpaces_WhenRead_ThenItIsSkipped() {
        List<RawRow> rows = read(utf8(HEADER + "\n   \n" + ROW)).rows();

        assertThat(rows)
                .singleElement()
                .satisfies(row -> assertThat(row.number().value()).isEqualTo(3));
    }

    @Test
    void GivenEmptyRowsAfterTheLastRow_WhenRead_ThenNoRowIsAdded() {
        assertThat(read(utf8(HEADER + "\n" + ROW + "\n\n\n")).rows()).hasSize(1);
    }

    @Test
    void GivenARowWithOneCellFilled_WhenRead_ThenItIsARow() {
        assertThat(read(utf8(HEADER + "\n" + ",,,,,,,,,,,R1")).rows()).hasSize(1);
    }

    @Test
    void GivenARowWithABlankPriorityCell_WhenRead_ThenTheCellIsPresentAndEmpty() {
        String blankPriority = "Cohen,Herzl 5,0501234567,10/11/2026,08:00,12:00,10,20,15,,no,R1";

        RawRow row = read(utf8(HEADER + "\n" + blankPriority)).rows().getFirst();
        assertThat(row.value(ImportColumn.PRIORITY)).hasValue("");
    }

    // --- the data-row cap (NFR-287) ---

    @Test
    void GivenAThousandDataRows_WhenRead_ThenEveryRowIsRead() {
        assertThat(read(utf8(fileWithDataRows(1000))).rows()).hasSize(1000);
    }

    @Test
    void GivenAThousandAndOneDataRows_WhenRead_ThenRefusedAsTooManyRowsNamingTheLimit() {
        FileRefusal refusal = refusalOf(utf8(fileWithDataRows(1001)));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.TOO_MANY_ROWS);
        assertThat(refusal.params()).containsEntry("limit", 1000);
    }

    @Test
    void GivenALineOverTheCap_WhenRead_ThenRefusedAsLineTooLongNamingItsRowAndTheLimit() {
        String longRow = ROW + ",".repeat(OrderFileReader.MAX_LINE_CHARS - ROW.length() + 1);

        FileRefusal refusal = refusalOf(utf8(HEADER + "\n" + ROW + "\n" + longRow + "\n"));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.LINE_TOO_LONG);
        assertThat(refusal.params()).containsEntry("row", 3L).containsEntry("limit", OrderFileReader.MAX_LINE_CHARS);
    }

    /** The parser ends a record at a line feed, a carriage return or both, so the cap does too. */
    @ParameterizedTest(name = "break={0}")
    @ValueSource(strings = {"\n", "\r", "\r\n"})
    void GivenAThousandRowsWithAnyLineEnding_WhenRead_ThenNoLineIsTooLong(String lineBreak) {
        String rows = String.join(lineBreak, Collections.nCopies(OrderFileReader.MAX_DATA_ROWS, ROW));

        assertThat(read(utf8(HEADER + lineBreak + rows)).rows()).hasSize(OrderFileReader.MAX_DATA_ROWS);
    }

    @Test
    void GivenALineAtTheCap_WhenRead_ThenItIsNotRefusedForItsLength() {
        String atTheCap = ROW + " ".repeat(OrderFileReader.MAX_LINE_CHARS - ROW.length());

        assertThat(read(utf8(HEADER + "\n" + atTheCap + "\n")).rows()).hasSize(1);
    }

    /** One row of millions of cells, under the file's 5 MB, used to run a 128 MB heap out. */
    @Test
    void GivenAFileOfOneRowOfMillionsOfCells_WhenRead_ThenRefusedBeforeItIsParsed() {
        String cells = ",".repeat(5 * 1024 * 1024 - HEADER.length() - 2);

        assertRefused(utf8(HEADER + "\n" + cells), FileRefusal.Reason.LINE_TOO_LONG);
    }

    @Test
    void GivenAThousandDataRowsWithEmptyRowsBetween_WhenRead_ThenEveryDataRowIsRead() {
        String file =
                HEADER + "\n" + IntStream.range(0, 1000).mapToObj(n -> ROW).collect(Collectors.joining("\n\n"));

        assertThat(read(utf8(file)).rows()).hasSize(1000);
    }

    @Test
    void GivenAThousandAndOneRowsThenABrokenQuote_WhenRead_ThenRefusedAsTooManyRows() {
        String file = fileWithDataRows(1001) + "\n" + "\"Cohen\"x,Herzl 5";

        assertThat(refusalOf(utf8(file)).reason()).isEqualTo(FileRefusal.Reason.TOO_MANY_ROWS);
    }

    // --- cell counts (ADR-172 decision 11) ---

    @Test
    void GivenARowShorterThanTheHeader_WhenRead_ThenItCarriesItsCellCount() {
        RawRow row =
                read(utf8(HEADER + "\n" + "Cohen,Herzl 5,0501234567")).rows().getFirst();

        assertThat(row.cellCount()).isEqualTo(3);
        assertThat(row.headerWidth()).isEqualTo(12);
        assertThat(row.widthMatchesHeader()).isFalse();
    }

    @Test
    void GivenARowWithAFilledCellPastTheHeader_WhenRead_ThenItCarriesItsCellCount() {
        RawRow row = read(utf8(HEADER + "\n" + ROW + ",extra")).rows().getFirst();

        assertThat(row.cellCount()).isEqualTo(13);
        assertThat(row.headerWidth()).isEqualTo(12);
        assertThat(row.widthMatchesHeader()).isFalse();
    }

    @Test
    void GivenAFilledCellPastAPaddedHeader_WhenRead_ThenItsRowCarriesItsCellCount() {
        RawRow row = read(utf8(HEADER + ",\n" + ROW + ",X")).rows().getFirst();

        assertThat(row.headerWidth()).isEqualTo(12);
        assertThat(row.cellCount()).isEqualTo(13);
        assertThat(row.widthMatchesHeader()).isFalse();
    }

    @Test
    void GivenTrailingEmptyCellsPastTheHeader_WhenRead_ThenTheRowIsRead() {
        RawRow row = read(utf8(HEADER + "\n" + ROW + ", ,")).rows().getFirst();

        assertThat(row.cellCount()).isEqualTo(12);
        assertThat(row.widthMatchesHeader()).isTrue();
    }

    // --- broken quotes and line breaks (FR-416, FR-418) ---

    @Test
    void GivenAQuoteNotDoubledInRowThree_WhenRead_ThenRefusedNamingRowThreeWithoutItsText() {
        FileRefusal refusal = refusalOf(utf8(HEADER + "\n" + ROW + "\n" + "\"Cohen\"x,Herzl 5,0501234567"));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsExactly(entry("row", 3L));
    }

    @Test
    void GivenAQuoteNeverClosed_WhenRead_ThenRefusedNamingTheRowItOpensIn() {
        FileRefusal refusal = refusalOf(utf8(HEADER + "\n" + ROW + "\n" + "\"Cohen,Herzl 5,0501234567"));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsEntry("row", 3L);
    }

    @Test
    void GivenABrokenQuoteInTheHeader_WhenRead_ThenRefusedNamingRowOne() {
        FileRefusal refusal = refusalOf(utf8("\"customer_name\"x,address\n" + ROW));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsEntry("row", 1L);
    }

    @Test
    void GivenAQuoteLeftOpenAndClosedByAnInchMarkTwoRowsLater_WhenRead_ThenRefusedNamingTheRowItOpensIn() {
        String file = HEADER + "\n" + ROW + "\n" + "Cohen,\"Herzl\n5\n55\",0501234567";

        FileRefusal refusal = refusalOf(utf8(file));
        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsEntry("row", 3L);
    }

    @ParameterizedTest(name = "break={0}")
    @ValueSource(strings = {"\n", "\r", "\r\n"})
    void GivenAQuotedCellWithALineBreak_WhenRead_ThenRefusedNamingItsRow(String lineBreak) {
        String file = HEADER + "\n" + "Cohen,\"Herzl" + lineBreak + "5\",0501234567";

        FileRefusal refusal = refusalOf(utf8(file));
        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsEntry("row", 2L);
    }

    @Test
    void GivenAnEmptyRowAboveABrokenQuote_WhenRead_ThenTheRefusalCountsItsPlace() {
        FileRefusal refusal = refusalOf(utf8(HEADER + "\n" + ROW + "\n\n" + "\"Cohen\"x,Herzl 5"));

        assertThat(refusal.reason()).isEqualTo(FileRefusal.Reason.MALFORMED);
        assertThat(refusal.params()).containsEntry("row", 4L);
    }

    @Test
    void GivenABrokenQuote_WhenRefused_ThenTheRefusalQuotesNoCellText() {
        FileRefusal refusal = refusalOf(utf8(HEADER + "\n" + "\"Cohen\"x,Herzl 5"));

        assertThat(refusal.params().values()).containsExactly(2L);
    }

    @Test
    void GivenADoubledQuoteInsideAQuotedCell_WhenRead_ThenTheCellHoldsOneQuoteMark() {
        String row = "\"a\"\"b\",Herzl 5,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

        RawRow read = read(utf8(HEADER + "\n" + row)).rows().getFirst();
        assertThat(read.value(ImportColumn.CUSTOMER_NAME)).contains("a\"b");
    }

    @Test
    void GivenAnUnquotedCellHoldingGershayim_WhenRead_ThenItIsReadAsWritten() {
        String row = "Cohen,הרצל 5 ת\"א,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

        RawRow read = read(utf8(HEADER + "\n" + row)).rows().getFirst();
        assertThat(read.value(ImportColumn.ADDRESS)).contains("הרצל 5 ת\"א");
    }

    // --- quoted comma (FR-309), CRLF ---

    @Test
    void GivenAQuotedAddressWithAComma_WhenRead_ThenItIsOneField() {
        String row = "Cohen,\"Herzl 5, Apt 2\",0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

        RawRow read = read(utf8(HEADER + "\n" + row)).rows().getFirst();
        assertThat(read.value(ImportColumn.ADDRESS)).hasValue("Herzl 5, Apt 2");
    }

    @Test
    void GivenCrlfLineEndings_WhenRead_ThenTheLastColumnHasNoCarriageReturn() {
        RawRow read = read(utf8(HEADER + "\r\n" + ROW + "\r\n")).rows().getFirst();

        assertThat(read.value(ImportColumn.REFERENCE)).hasValue("R1");
    }

    // --- the public codes and redaction (NFR-19, NFR-144) ---

    @Test
    void GivenTheRefusalReasons_WhenTheirCodesAreRead_ThenEachReasonHasItsPublicCode() {
        Map<FileRefusal.Reason, String> codes = Arrays.stream(FileRefusal.Reason.values())
                .collect(Collectors.toMap(reason -> reason, FileRefusal.Reason::code));

        assertThat(codes)
                .isEqualTo(Map.ofEntries(
                        entry(FileRefusal.Reason.TOO_LARGE, "BODY_TOO_LARGE"),
                        entry(FileRefusal.Reason.WORKBOOK, "IMPORT_FILE_IS_A_WORKBOOK"),
                        entry(FileRefusal.Reason.FORBIDDEN_BYTES, "IMPORT_FILE_HAS_FORBIDDEN_BYTES"),
                        entry(FileRefusal.Reason.NOT_UTF8, "IMPORT_FILE_NOT_UTF8"),
                        entry(FileRefusal.Reason.TOO_MANY_ROWS, "IMPORT_FILE_TOO_MANY_ROWS"),
                        entry(FileRefusal.Reason.MALFORMED, "IMPORT_FILE_MALFORMED"),
                        entry(FileRefusal.Reason.LINE_TOO_LONG, "IMPORT_FILE_LINE_TOO_LONG"),
                        entry(FileRefusal.Reason.NO_HEADER, "IMPORT_FILE_NO_HEADER"),
                        entry(FileRefusal.Reason.UNKNOWN_COLUMN, "IMPORT_FILE_UNKNOWN_COLUMN"),
                        entry(FileRefusal.Reason.REPEATED_COLUMN, "IMPORT_FILE_REPEATED_COLUMN"),
                        entry(FileRefusal.Reason.MISSING_COLUMN, "IMPORT_FILE_MISSING_COLUMN"),
                        entry(FileRefusal.Reason.EMPTY, "IMPORT_FILE_EMPTY")));
    }

    @Test
    void GivenARawRow_WhenPrinted_ThenItIsRedacted() {
        RawRow row = read(utf8(HEADER + "\n" + ROW)).rows().getFirst();

        assertThat(row).hasToString("RawRow[redacted]");
        assertThat(row.toString()).doesNotContain("Cohen", "Herzl");
    }

    @Test
    void GivenARefusal_WhenPrinted_ThenOnlyTheReasonShows() {
        FileRefusal refusal = refusalOf(utf8(HEADER + ",surname\n" + ROW + ",x"));

        assertThat(refusal).hasToString("FileRefusal[UNKNOWN_COLUMN]");
        assertThat(refusal.toString()).doesNotContain("13", "position");
    }

    // --- helpers ---

    private OrderFileReadResult.Read read(byte[] bytes) {
        OrderFileReadResult result = reader.read(bytes);
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return (OrderFileReadResult.Read) result;
    }

    private void assertRefused(byte[] bytes, FileRefusal.Reason reason) {
        assertThat(refusalOf(bytes).reason()).isEqualTo(reason);
    }

    private FileRefusal refusalOf(byte[] bytes) {
        OrderFileReadResult result = reader.read(bytes);
        assertThat(result).isInstanceOf(OrderFileReadResult.Refused.class);
        return ((OrderFileReadResult.Refused) result).refusal();
    }

    private static List<ImportColumn> mandatoryColumns() {
        return List.of(
                ImportColumn.CUSTOMER_NAME,
                ImportColumn.ADDRESS,
                ImportColumn.PHONE,
                ImportColumn.DATE,
                ImportColumn.WINDOW_START,
                ImportColumn.WINDOW_END,
                ImportColumn.WEIGHT_KG,
                ImportColumn.VOLUME_L,
                ImportColumn.SERVICE_MIN,
                ImportColumn.PRIORITY,
                ImportColumn.LEAVE_AT_DOOR,
                ImportColumn.REFERENCE);
    }

    private static Stream<String> headers(String... names) {
        return Stream.of(names);
    }

    private static String fileWithDataRows(int dataRows) {
        return HEADER + "\n" + IntStream.range(0, dataRows).mapToObj(n -> ROW).collect(Collectors.joining("\n"));
    }

    private static byte[] filePaddedTo(int length) {
        byte[] body = utf8(HEADER + "\n" + ROW + "\n");
        byte[] padded = new byte[length];
        System.arraycopy(body, 0, padded, 0, body.length);
        Arrays.fill(padded, body.length, length, (byte) '\n');
        return padded;
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] withUtf8Bom(String text) {
        byte[] body = utf8(text);
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);
        return withBom;
    }

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    private static byte[] tableA1() {
        return resource("/import/table-a1.csv");
    }

    private static byte[] resource(String name) {
        try (InputStream file = OrderFileReaderTest.class.getResourceAsStream(name)) {
            return Objects.requireNonNull(file, name + " is on the test classpath")
                    .readAllBytes();
        } catch (IOException e) {
            throw new AssertionError(name + " could not be read", e);
        }
    }
}
