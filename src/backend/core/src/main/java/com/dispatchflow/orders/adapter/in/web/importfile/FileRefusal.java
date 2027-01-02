package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.ImportColumn;
import java.util.Map;
import java.util.Objects;

/**
 * Why the reader refused a file. The refusal is the reader's, not the domain's: a file refused here
 * never reaches a use case. {@code OrderImportController} writes {@code AuditLog.recordRefusal}
 * (NFR-23), and {@code OrdersErrorHandler} answers the matching problem response.
 *
 * <p>Each reason's {@link #code} is its public problem code, which the refusal's audit record
 * carries and the contract's {@code previewOrderImport} lists. The params never hold a cell's text
 * (NFR-19, ADR-043): they name a column by its key, such as {@code WEIGHT_KG}, as a row's error
 * names it, a 1-based header position, a row number or a limit, never a header's own text, which
 * can be a customer's name in a file saved without its header line. The web app holds the file, so
 * it can show the dispatcher the header at a named position itself.
 *
 * @param reason why the file was refused
 * @param params the detail of the reason, each a number or a column's key; empty for {@code
 *     TOO_LARGE}, {@code WORKBOOK}, {@code FORBIDDEN_BYTES}, {@code NOT_UTF8}, {@code NO_HEADER}
 *     and {@code EMPTY}
 */
public record FileRefusal(Reason reason, Map<String, Object> params) {

    /** Checks both parts are given and copies the params. */
    public FileRefusal {
        Objects.requireNonNull(reason, "reason");
        params = Map.copyOf(params);
    }

    /** The file is larger than the 5 MB limit (NFR-37). */
    static FileRefusal tooLarge() {
        return new FileRefusal(Reason.TOO_LARGE, Map.of());
    }

    /** The bytes start with the zip signature, so the file is a workbook; Excel is not in the Alpha. */
    static FileRefusal workbook() {
        return new FileRefusal(Reason.WORKBOOK, Map.of());
    }

    /** The bytes carry a UTF-16 byte order mark or a NUL byte (FR-314). */
    static FileRefusal forbiddenBytes() {
        return new FileRefusal(Reason.FORBIDDEN_BYTES, Map.of());
    }

    /** The bytes do not decode as strict UTF-8 (FR-209); Windows-1255 is not in the Alpha. */
    static FileRefusal notUtf8() {
        return new FileRefusal(Reason.NOT_UTF8, Map.of());
    }

    /** The file has no data row: a header but no row below it, or no readable content at all — zero
     * bytes, only a UTF-8 byte order mark, or only rows whose cells are all blank. */
    static FileRefusal empty() {
        return new FileRefusal(Reason.EMPTY, Map.of());
    }

    /** The first line is no header: blank before content, or naming no column (FR-309). */
    static FileRefusal noHeader() {
        return new FileRefusal(Reason.NO_HEADER, Map.of());
    }

    /**
     * The file holds more than the limit of data rows (NFR-287).
     *
     * @param limit the most data rows a file may hold
     */
    static FileRefusal tooManyRows(int limit) {
        return new FileRefusal(Reason.TOO_MANY_ROWS, Map.of("limit", limit));
    }

    /**
     * A quote is left open or not doubled, or a line break sits inside a cell (FR-416, FR-418).
     *
     * @param row the spreadsheet row the problem is on, from the reader's own count
     */
    static FileRefusal malformed(long row) {
        return new FileRefusal(Reason.MALFORMED, Map.of("row", row));
    }

    /**
     * A line is longer than the reader reads.
     *
     * @param row the line's 1-based number in the file, the header being 1
     * @param limit the most characters a line may hold
     */
    static FileRefusal lineTooLong(long row, int limit) {
        return new FileRefusal(Reason.LINE_TOO_LONG, Map.of("row", row, "limit", limit));
    }

    /**
     * The header lacks one of Table A.1's twelve columns (FR-309).
     *
     * @param column the missing column
     */
    static FileRefusal missingColumn(ImportColumn column) {
        return new FileRefusal(Reason.MISSING_COLUMN, Map.of("column", column.name()));
    }

    /**
     * The header names one column twice, whichever two aliases it came under (FR-309).
     *
     * @param column the repeated column
     */
    static FileRefusal repeatedColumn(ImportColumn column) {
        return new FileRefusal(Reason.REPEATED_COLUMN, Map.of("column", column.name()));
    }

    /**
     * The header names a column the alias table does not know, named by its 1-based position alone
     * (FR-309): the header's own text is never echoed, because a file saved without its header line
     * puts a data cell, such as a customer's name, in that position (NFR-19).
     *
     * @param position the 1-based position of the unknown header in the line
     */
    static FileRefusal unknownColumn(int position) {
        return new FileRefusal(Reason.UNKNOWN_COLUMN, Map.of("position", position));
    }

    /**
     * The reason's public problem code.
     *
     * @return the code
     */
    public String code() {
        return reason.code();
    }

    /**
     * A form that names the reason only, never the params (NFR-19).
     *
     * @return {@code FileRefusal[<reason>]}
     */
    @Override
    public String toString() {
        return "FileRefusal[" + reason + "]";
    }

    /** Why a file is refused before any of its rows reaches a use case. */
    public enum Reason {
        /**
         * Over the 5 MB limit (NFR-37). The multipart cap refuses such a file with 413 {@code
         * BODY_TOO_LARGE} before the reader runs, so this backstop answers the same code.
         */
        TOO_LARGE("BODY_TOO_LARGE"),
        /** A workbook, by its zip signature; Excel is not in the Alpha. */
        WORKBOOK("IMPORT_FILE_IS_A_WORKBOOK"),
        /** A UTF-16 byte order mark or a NUL byte (FR-314). */
        FORBIDDEN_BYTES("IMPORT_FILE_HAS_FORBIDDEN_BYTES"),
        /** Not strict UTF-8 (FR-209). */
        NOT_UTF8("IMPORT_FILE_NOT_UTF8"),
        /** More than the data-row limit (NFR-287). */
        TOO_MANY_ROWS("IMPORT_FILE_TOO_MANY_ROWS"),
        /** A broken quote or a line break inside a cell (FR-416, FR-418). */
        MALFORMED("IMPORT_FILE_MALFORMED"),
        /**
         * A line longer than any row the columns' limits allow, refused before the parser builds it
         * as one record: a single line of millions of cells would run the heap out.
         */
        LINE_TOO_LONG("IMPORT_FILE_LINE_TOO_LONG"),
        /** No header line: a blank first line before content, or one naming no column (FR-309). */
        NO_HEADER("IMPORT_FILE_NO_HEADER"),
        /** A header names a column the alias table does not know (FR-309). */
        UNKNOWN_COLUMN("IMPORT_FILE_UNKNOWN_COLUMN"),
        /** A header names one column twice (FR-309). */
        REPEATED_COLUMN("IMPORT_FILE_REPEATED_COLUMN"),
        /** A header lacks one of Table A.1's twelve columns (FR-309). */
        MISSING_COLUMN("IMPORT_FILE_MISSING_COLUMN"),
        /** No data row: a header with no row below it, or no readable content (zero bytes, a byte
         * order mark only, or only blank rows). */
        EMPTY("IMPORT_FILE_EMPTY");

        private final String code;

        Reason(String code) {
            this.code = code;
        }

        /**
         * The reason's public problem code.
         *
         * @return the code
         */
        public String code() {
            return code;
        }
    }
}
