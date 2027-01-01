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
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads an uploaded order file's bytes into numbered rows of named fields, or refuses it with its
 * reason (FR-10, FR-209, FR-309, FR-314, FR-412, FR-415, FR-416, FR-418, NFR-37, NFR-287, ADR-086,
 * ADR-172). It is part of the module's web adapter, so no use case or domain class reads a file's
 * bytes.
 *
 * <p>The bytes are read in ADR-086's fixed order: an over-size file (NFR-37), then a workbook, then
 * a UTF-16 byte order mark or a NUL byte (FR-314), then bytes that are not strict UTF-8 (FR-209),
 * then a line of more than {@value #MAX_LINE_CHARS} characters (NFR-287), which the parser would
 * build whole as one record, are each refused before the file is parsed. The Alpha reads strict
 * UTF-8 only, so the reader always answers {@link FileEncoding#UTF_8}; Windows-1255 and Excel are
 * read once that is built (TS §6).
 *
 * <p>Rows are numbered as a spreadsheet shows them: the header is row 1 and the first data row is 2
 * (FR-412). An empty row — an empty line, a line of only spaces or a line of only commas — is
 * skipped but keeps its place, so the rows below keep their numbers (FR-415). A broken quote or a
 * line break inside a cell refuses the whole file, naming the row (FR-416, FR-418); a file of more
 * than {@value #MAX_DATA_ROWS} data rows is refused before any row is checked (NFR-287). Besides
 * the file's text, the reader holds only the header and the rows it keeps: it reads the records one
 * by one.
 *
 * <p>A file is also refused when its first line is no header, when the header names an unknown or
 * repeated column or lacks one of Table A.1's twelve (FR-309), and when it has no data row.
 *
 * <p>{@code OrderImportController} holds the one instance.
 */
public class OrderFileReader {

    /** The 5 MB upload limit (NFR-37, ADR-086 step 1), the first check and a backstop to the multipart cap. */
    static final int MAX_FILE_BYTES = 5 * 1024 * 1024;

    /** The most data rows a file may hold (NFR-287, ADR-172 decision 9); empty rows don't count. */
    static final int MAX_DATA_ROWS = 1000;

    /**
     * The most characters a line may hold. A row's text cells hold at most 1,300 code points (a note
     * of 500, an address of 200, and six names, codes and references of 100), the kernel accepts up to
     * 8 raw characters for each, and quoting adds at most one for each quote, so a legal row stays
     * under about 12,500.
     */
    static final int MAX_LINE_CHARS = 16_384;

    private static final byte[] ZIP_SIGNATURE = {0x50, 0x4B, 0x03, 0x04};
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
    private static final byte[] UTF16_BE_BOM = {(byte) 0xFE, (byte) 0xFF};
    private static final byte[] UTF16_LE_BOM = {(byte) 0xFF, (byte) 0xFE};

    // RFC 4180's comma delimiter and double quotes, with empty lines kept as records (not dropped),
    // so CSVRecord.getRecordNumber() is the spreadsheet row: an empty row is counted too, so the
    // rows after it keep their numbers (FR-412). The library's lenient settings stay off, so no
    // cell's text is changed and no later row is swallowed into an unclosed cell.
    private static final CSVFormat FORMAT =
            CSVFormat.DEFAULT.builder().setIgnoreEmptyLines(false).get();

    /**
     * Reads the file.
     *
     * @param bytes the uploaded file's bytes
     * @return the rows it read, or the reason it was refused
     */
    public OrderFileReadResult read(byte[] bytes) {
        if (bytes.length > MAX_FILE_BYTES) {
            return refused(FileRefusal.tooLarge());
        }
        if (startsWith(bytes, ZIP_SIGNATURE)) {
            return refused(FileRefusal.workbook());
        }
        if (startsWith(bytes, UTF16_BE_BOM) || startsWith(bytes, UTF16_LE_BOM) || hasNulByte(bytes)) {
            return refused(FileRefusal.forbiddenBytes());
        }
        String text;
        try {
            text = decodeStrictUtf8(bytes);
        } catch (CharacterCodingException notUtf8) {
            return refused(FileRefusal.notUtf8());
        }
        OptionalLong longLine = firstLineLongerThanTheCap(text);
        if (longLine.isPresent()) {
            return refused(FileRefusal.lineTooLong(longLine.getAsLong(), MAX_LINE_CHARS));
        }
        return parse(text, sha256(bytes));
    }

    /**
     * The first line over {@link #MAX_LINE_CHARS}, by its 1-based number, before any is parsed. A line
     * ends where the parser ends a record: at a line feed, a carriage return, or both.
     */
    private static OptionalLong firstLineLongerThanTheCap(String text) {
        long number = 0;
        for (Iterator<String> lines = text.lines().iterator(); lines.hasNext(); ) {
            number++;
            if (lines.next().length() > MAX_LINE_CHARS) {
                return OptionalLong.of(number);
            }
        }
        return OptionalLong.empty();
    }

    private OrderFileReadResult parse(String text, FileHash hash) {
        try (CSVParser parser = CSVParser.parse(text, FORMAT)) {
            Iterator<CSVRecord> records = parser.iterator();

            CSVRecord header;
            try {
                if (!records.hasNext()) {
                    return refused(FileRefusal.empty());
                }
                header = records.next();
            } catch (UncheckedIOException brokenQuote) {
                return refused(FileRefusal.malformed(1));
            }
            if (hasLineBreak(header)) {
                return refused(FileRefusal.malformed(1));
            }
            List<String> headerCells = withoutTrailingBlanks(header);
            if (headerCells.isEmpty()) {
                return refuseHeaderlessOrEmpty(records);
            }
            Optional<FileRefusal> headerProblem = headerProblem(headerCells);
            if (headerProblem.isPresent()) {
                return refused(headerProblem.orElseThrow());
            }
            List<ImportColumn> columns = columnsOf(headerCells);
            int headerWidth = columns.size();

            List<RawRow> rows = new ArrayList<>();
            int dataRows = 0;
            long lastRecordNumber = header.getRecordNumber();
            while (true) {
                CSVRecord record;
                try {
                    if (!records.hasNext()) {
                        break;
                    }
                    record = records.next();
                } catch (UncheckedIOException brokenQuote) {
                    return refused(FileRefusal.malformed(lastRecordNumber + 1));
                }
                lastRecordNumber = record.getRecordNumber();
                // A line break inside a cell refuses the file, even on a row that is otherwise empty
                // (FR-418, ADR-172 decision 11), so it is checked before the row is skipped as empty.
                if (hasLineBreak(record)) {
                    return refused(FileRefusal.malformed(record.getRecordNumber()));
                }
                if (isEmpty(record)) {
                    continue;
                }
                if (++dataRows > MAX_DATA_ROWS) {
                    return refused(FileRefusal.tooManyRows(MAX_DATA_ROWS));
                }
                rows.add(toRawRow(record, columns, headerWidth));
            }
            if (rows.isEmpty()) {
                return refused(FileRefusal.empty());
            }
            return new OrderFileReadResult.Read(rows, FileEncoding.UTF_8, hash);
        } catch (IOException impossible) {
            // Parsing and closing a String source do no I/O, so this never runs. If it ever did it is
            // a real fault, not a user's malformed file, so it is not an IMPORT_FILE_MALFORMED refusal.
            throw new UncheckedIOException(impossible);
        }
    }

    /**
     * Refuses a file whose first line is blank: as {@code EMPTY} when every other row is blank too,
     * otherwise as {@code NO_HEADER}, also when a later row has a broken quote.
     */
    private static OrderFileReadResult refuseHeaderlessOrEmpty(Iterator<CSVRecord> records) {
        while (true) {
            CSVRecord record;
            try {
                if (!records.hasNext()) {
                    return refused(FileRefusal.empty());
                }
                record = records.next();
            } catch (UncheckedIOException brokenQuote) {
                return refused(FileRefusal.noHeader());
            }
            if (!isEmpty(record)) {
                return refused(FileRefusal.noHeader());
            }
        }
    }

    /** The header cells without the trailing blank ones a spreadsheet's padding leaves. */
    private static List<String> withoutTrailingBlanks(CSVRecord header) {
        int width = header.size();
        while (width > 0 && header.get(width - 1).isBlank()) {
            width--;
        }
        List<String> cells = new ArrayList<>(width);
        for (int column = 0; column < width; column++) {
            cells.add(header.get(column));
        }
        return cells;
    }

    /** The header's refusal, if any: no header, an unknown column, a repeat, or a missing one. */
    private static Optional<FileRefusal> headerProblem(List<String> headerCells) {
        List<ImportColumn> resolved = new ArrayList<>(headerCells.size());
        for (int position = 0; position < headerCells.size(); position++) {
            Optional<ImportColumn> column = ColumnAliases.findColumn(headerCells.get(position));
            if (column.isEmpty()) {
                return Optional.of(unknownColumnOrNoHeader(headerCells, position));
            }
            resolved.add(column.orElseThrow());
        }
        EnumSet<ImportColumn> seen = EnumSet.noneOf(ImportColumn.class);
        for (ImportColumn column : resolved) {
            if (!seen.add(column)) {
                return Optional.of(FileRefusal.repeatedColumn(column));
            }
        }
        for (ImportColumn required : ColumnAliases.MANDATORY) {
            if (!seen.contains(required)) {
                return Optional.of(FileRefusal.missingColumn(required));
            }
        }
        return Optional.empty();
    }

    /**
     * The refusal for the first unknown header cell: no header when no cell of the whole line resolves
     * (the line is data, not a header), else an unknown column named by its 1-based position alone,
     * because a header's text can be a customer's name in a file saved without its header.
     */
    private static FileRefusal unknownColumnOrNoHeader(List<String> headerCells, int unknownPosition) {
        boolean anyResolved = headerCells.stream()
                .anyMatch(cell -> ColumnAliases.findColumn(cell).isPresent());
        return anyResolved ? FileRefusal.unknownColumn(unknownPosition + 1) : FileRefusal.noHeader();
    }

    private static List<ImportColumn> columnsOf(List<String> headerCells) {
        List<ImportColumn> columns = new ArrayList<>(headerCells.size());
        for (String name : headerCells) {
            columns.add(ColumnAliases.findColumn(name).orElseThrow());
        }
        return columns;
    }

    private static RawRow toRawRow(CSVRecord record, List<ImportColumn> columns, int headerWidth) {
        Map<ImportColumn, String> values = new EnumMap<>(ImportColumn.class);
        int shared = Math.min(headerWidth, record.size());
        for (int column = 0; column < shared; column++) {
            values.put(columns.get(column), record.get(column));
        }
        return new RawRow(
                RowNumber.of((int) record.getRecordNumber()), values, cellCount(record, headerWidth), headerWidth);
    }

    /** The row's cell count, not counting the blank cells a spreadsheet pads past the header. */
    private static int cellCount(CSVRecord record, int headerWidth) {
        int cells = record.size();
        while (cells > headerWidth && record.get(cells - 1).isBlank()) {
            cells--;
        }
        return cells;
    }

    private static boolean isEmpty(CSVRecord record) {
        for (int column = 0; column < record.size(); column++) {
            if (!record.get(column).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasLineBreak(CSVRecord record) {
        for (int column = 0; column < record.size(); column++) {
            String cell = record.get(column);
            if (cell.indexOf('\n') >= 0 || cell.indexOf('\r') >= 0) {
                return true;
            }
        }
        return false;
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
