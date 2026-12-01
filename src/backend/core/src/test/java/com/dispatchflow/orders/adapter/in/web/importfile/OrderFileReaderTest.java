package com.dispatchflow.orders.adapter.in.web.importfile;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.RowNumber;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/**
 * The file reader's specification (FR-10, FR-209, FR-309, FR-314, ADR-086): it reads Table A.1's
 * rows and refuses each unreadable file with its reason, quoting no cell's text.
 */
class OrderFileReaderTest {

    /** A valid header of Table A.1's twelve columns, in their canonical names. */
    private static final String HEADER = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference";

    /** A data row aligned to {@link #HEADER}. */
    private static final String ROW = "דני,הרצל 5,0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

    private final OrderFileReader reader = new OrderFileReader();

    @Test
    void GivenAUtf8FileWithAByteOrderMark_WhenRead_ThenTheFirstHeaderIsCustomerName() {
        OrderFileReadResult result = reader.read(withUtf8Bom(HEADER + "\n" + ROW));

        OrderFileReadResult.Read read = read(result);
        assertThat(read.encoding()).isEqualTo(FileEncoding.UTF_8);
        assertThat(read.rows()).hasSize(1);
        assertThat(read.rows().get(0).value(ImportColumn.CUSTOMER_NAME)).contains("דני");
    }

    @Test
    void GivenAUtf16ByteOrderMark_WhenRead_ThenRefused() {
        byte[] utf16LittleEndian = {(byte) 0xFF, (byte) 0xFE, 'a', 0x00};

        assertRefused(reader.read(utf16LittleEndian), FileRefusal.Reason.FORBIDDEN_BYTES);
    }

    @Test
    void GivenANulByte_WhenRead_ThenRefused() {
        byte[] bytesWithNul = {'c', 's', 'v', 0, 'd', 'a', 't', 'a'};

        assertRefused(reader.read(bytesWithNul), FileRefusal.Reason.FORBIDDEN_BYTES);
    }

    @Test
    void GivenWindows1255Hebrew_WhenRead_ThenRefusedAsNotUtf8() {
        // אבג in Windows-1255: bytes undefined as a UTF-8 sequence.
        byte[] windows1255 = {(byte) 0xE0, (byte) 0xE1, (byte) 0xE2};

        assertRefused(reader.read(windows1255), FileRefusal.Reason.NOT_UTF8);
    }

    @Test
    void GivenAZipFile_WhenRead_ThenRefusedAsAWorkbook() {
        byte[] zip = {0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00};

        assertRefused(reader.read(zip), FileRefusal.Reason.WORKBOOK);
    }

    @Test
    void GivenHebrewHeaders_WhenRead_ThenEachMapsToItsColumn() {
        String hebrew =
                "שם לקוח,כתובת,טלפון,תאריך,חלון פתיחה,חלון סגירה," + "משקל,נפח,זמן שירות,עדיפות,השאר בדלת,אסמכתא";

        OrderFileReadResult.Read read = read(reader.read(utf8(hebrew + "\n" + ROW)));
        assertThat(read.rows().get(0).values().keySet()).containsExactlyInAnyOrderElementsOf(ColumnAliases.MANDATORY);
    }

    @Test
    void GivenTableA1sHeaderLine_WhenRead_ThenEachOfItsTwelveHeadersMapsToItsColumn() {
        String tableA1 = "ref,name,address,phone,date,from,to,kg,litres,min,pri,door";

        OrderFileReadResult.Read read = read(reader.read(utf8(tableA1 + "\n" + ROW)));
        assertThat(read.rows().get(0).values().keySet()).containsExactlyInAnyOrderElementsOf(ColumnAliases.MANDATORY);
    }

    @Test
    void GivenAFileWithOnlyTableA1sTwelveColumns_WhenRead_ThenItIsReadWithoutTheSixOptionalOnes() {
        OrderFileReadResult.Read read = read(reader.read(utf8(HEADER + "\n" + ROW)));

        assertThat(read.rows().get(0).values().keySet())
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

        assertRefusedNaming(reader.read(utf8(withoutPri)), FileRefusal.Reason.MISSING_COLUMN, "column", "priority");
    }

    @Test
    void GivenOneColumnUnderTwoAliases_WhenRead_ThenRefusedAsRepeated() {
        String twice = "name,customer_name,address,phone,date,from,to,kg,litres,min,pri,door";

        assertRefusedNaming(reader.read(utf8(twice)), FileRefusal.Reason.REPEATED_COLUMN, "column", "customer_name");
    }

    @Test
    void GivenAnUnknownColumn_WhenRead_ThenRefusedNamingIt() {
        assertRefusedNaming(
                reader.read(utf8(HEADER + ",surname")), FileRefusal.Reason.UNKNOWN_COLUMN, "header", "surname");
    }

    @Test
    void GivenAQuotedAddressWithACommaAndALineBreak_WhenRead_ThenItIsOneField() {
        String row = "דני,\"רחוב הרצל 5, דירה 2\nבאר שבע\",0501234567,10/11/2026,08:00,12:00,10,20,15,3,no,R1";

        OrderFileReadResult.Read read = read(reader.read(utf8(HEADER + "\n" + row)));
        assertThat(read.rows()).hasSize(1);
        assertThat(read.rows().get(0).value(ImportColumn.ADDRESS))
                .hasValueSatisfying(address -> assertThat(address).contains(",").contains("\n"));
    }

    @Test
    void GivenOnlyAHeader_WhenRead_ThenRefusedAsEmpty() {
        assertRefused(reader.read(utf8(HEADER)), FileRefusal.Reason.EMPTY);
    }

    @Test
    void GivenTableA1sFourRows_WhenRead_ThenEveryRowComesBack() throws IOException {
        OrderFileReadResult.Read read = read(reader.read(tableA1Resource()));

        assertThat(read.rows()).hasSize(4);
        assertThat(read.rows().get(0).number()).isEqualTo(RowNumber.of(1));
        assertThat(read.rows().get(0).value(ImportColumn.REFERENCE)).contains("R-1001");
        assertThat(read.rows().get(3).number()).isEqualTo(RowNumber.of(4));
    }

    private static OrderFileReadResult.Read read(OrderFileReadResult result) {
        assertThat(result).isInstanceOf(OrderFileReadResult.Read.class);
        return (OrderFileReadResult.Read) result;
    }

    private static void assertRefused(OrderFileReadResult result, FileRefusal.Reason reason) {
        assertThat(result)
                .isInstanceOfSatisfying(
                        OrderFileReadResult.Refused.class,
                        refused -> assertThat(refused.refusal().reason()).isEqualTo(reason));
    }

    private static void assertRefusedNaming(
            OrderFileReadResult result, FileRefusal.Reason reason, String key, String name) {
        assertThat(result).isInstanceOfSatisfying(OrderFileReadResult.Refused.class, refused -> {
            assertThat(refused.refusal().reason()).isEqualTo(reason);
            assertThat(refused.refusal().params()).containsEntry(key, name);
        });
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

    private static byte[] tableA1Resource() throws IOException {
        try (InputStream file = OrderFileReaderTest.class.getResourceAsStream("/import/table-a1.csv")) {
            return Objects.requireNonNull(file, "the Table A.1 test file is on the classpath")
                    .readAllBytes();
        }
    }
}
