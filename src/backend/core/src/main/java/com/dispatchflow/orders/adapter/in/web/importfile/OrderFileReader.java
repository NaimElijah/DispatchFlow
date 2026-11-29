package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.RowNumber;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads an uploaded order file's bytes into numbered rows of named fields, or refuses it with its
 * reason (FR-10, FR-209, FR-309, FR-314, NFR-37, ADR-086). It is the CSV import's web adapter, so
 * Customers &amp; Orders never reads bytes.
 *
 * <p>The bytes are read in ADR-086's fixed order: an over-size file, then a workbook, then a UTF-16
 * byte order mark or a NUL byte, then bytes that are not strict UTF-8, are each refused before the
 * file is parsed. The Alpha reads strict UTF-8 only, so the reader always answers {@link
 * FileEncoding#UTF_8}; Windows-1255 and Excel arrive in M7 (TS §6).
 *
 * <p>#213's upload controller holds the one instance and wires it.
 */
public class OrderFileReader {

    /**
     * The 5 MB upload limit (NFR-37), read as mebibytes, as Spring reads {@code 8MB}. The multipart
     * cap sits above it (ADR-140 decision 5), so a file between the two reaches the reader and is
     * refused here, not by the container.
     */
    static final int MAX_FILE_BYTES = 5 * 1024 * 1024;

    private static final byte[] ZIP_SIGNATURE = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final byte[] UTF16_BE_BOM = {(byte) 0xFE, (byte) 0xFF};
    private static final byte[] UTF16_LE_BOM = {(byte) 0xFF, (byte) 0xFE};

    // The default CSV format reads RFC 4180's comma delimiter and double quotes, so a quoted field
    // may hold a comma or a line break, and it skips wholly blank lines.
    private static final CSVFormat FORMAT = CSVFormat.DEFAULT;

    /**
     * Reads the file.
     *
     * @param bytes the uploaded file's bytes
     * @return the rows it read, or the reason it was refused
     */
    public OrderFileReadResult read(byte[] bytes) {
        if (bytes.length > MAX_FILE_BYTES) {
            return refused(FileRefusal.Reason.TOO_LARGE);
        }
        if (startsWith(bytes, ZIP_SIGNATURE)) {
            return refused(FileRefusal.Reason.WORKBOOK);
        }
        if (startsWith(bytes, UTF16_BE_BOM) || startsWith(bytes, UTF16_LE_BOM) || hasNulByte(bytes)) {
            return refused(FileRefusal.Reason.FORBIDDEN_BYTES);
        }
        String text;
        try {
            text = decodeStrictUtf8(bytes);
        } catch (CharacterCodingException notUtf8) {
            return refused(FileRefusal.Reason.NOT_UTF8);
        }
        return parse(text, sha256(bytes));
    }

    private OrderFileReadResult parse(String text, FileHash hash) {
        List<CSVRecord> records;
        try (CSVParser parser = CSVParser.parse(text, FORMAT)) {
            records = parser.getRecords();
        } catch (IOException | UncheckedIOException malformed) {
            // Parsing a String does no real I/O; an unbalanced quote surfaces as an I/O error here.
            return refused(FileRefusal.Reason.MALFORMED);
        }
        if (records.isEmpty()) {
            return refused(FileRefusal.Reason.EMPTY);
        }
        List<ImportColumn> header = new ArrayList<>();
        for (String name : records.get(0)) {
            Optional<ImportColumn> column = ColumnAliases.resolve(name);
            if (column.isEmpty()) {
                return refused(FileRefusal.naming(FileRefusal.Reason.UNKNOWN_COLUMN, "header", name.strip()));
            }
            header.add(column.get());
        }
        EnumSet<ImportColumn> seen = EnumSet.noneOf(ImportColumn.class);
        for (ImportColumn column : header) {
            if (!seen.add(column)) {
                return refused(FileRefusal.naming(FileRefusal.Reason.REPEATED_COLUMN, "column", column.columnName()));
            }
        }
        for (ImportColumn required : ColumnAliases.MANDATORY) {
            if (!seen.contains(required)) {
                return refused(FileRefusal.naming(FileRefusal.Reason.MISSING_COLUMN, "column", required.columnName()));
            }
        }
        List<RawRow> rows = new ArrayList<>();
        for (int index = 1; index < records.size(); index++) {
            rows.add(rowOf(records.get(index), header, index));
        }
        if (rows.isEmpty()) {
            return refused(FileRefusal.Reason.EMPTY);
        }
        return new OrderFileReadResult.Read(rows, FileEncoding.UTF_8, hash);
    }

    private static RawRow rowOf(CSVRecord record, List<ImportColumn> header, int dataRowNumber) {
        Map<ImportColumn, String> values = new EnumMap<>(ImportColumn.class);
        for (int column = 0; column < header.size(); column++) {
            values.put(header.get(column), column < record.size() ? record.get(column) : "");
        }
        return new RawRow(RowNumber.of(dataRowNumber), values);
    }

    private static OrderFileReadResult refused(FileRefusal.Reason reason) {
        return new OrderFileReadResult.Refused(FileRefusal.of(reason));
    }

    private static OrderFileReadResult refused(FileRefusal refusal) {
        return new OrderFileReadResult.Refused(refusal);
    }

    private static String decodeStrictUtf8(byte[] bytes) throws CharacterCodingException {
        int offset = startsWith(bytes, UTF8_BOM) ? UTF8_BOM.length : 0;
        CharsetDecoder decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                .toString();
    }

    private static FileHash sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return new FileHash(HexFormat.of().formatHex(digest));
        } catch (NoSuchAlgorithmException absent) {
            throw new IllegalStateException("every JVM provides SHA-256", absent);
        }
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasNulByte(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }
}
