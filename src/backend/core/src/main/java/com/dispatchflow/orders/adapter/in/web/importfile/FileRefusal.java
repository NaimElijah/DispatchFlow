package com.dispatchflow.orders.adapter.in.web.importfile;

import java.util.Map;
import java.util.Objects;

/**
 * Why the reader refused a file (ADR-086, step 1 to 4). The refusal is the reader's, not the
 * domain's: a file refused here never reaches Customers & Orders, and #213's upload controller turns
 * it into the matching problem response and writes {@code AuditLog.refused} (NFR-23).
 *
 * <p>Each reason's {@link #code} is its public problem code. These codes are this pull request's
 * proposal for #140 to record in the contract, each with Hebrew and English text and a next step
 * (NFR-144). The params never hold a cell's text, only a header name the dispatcher must fix.
 *
 * @param reason why the file was refused
 * @param params the detail of the reason, such as the column it names; empty for most reasons
 */
public record FileRefusal(Reason reason, Map<String, String> params) {

    /** Checks both parts are given and copies the params. */
    public FileRefusal {
        Objects.requireNonNull(reason, "reason");
        params = Map.copyOf(params);
    }

    /**
     * A refusal with no detail.
     *
     * @param reason why the file was refused
     * @return the refusal
     */
    static FileRefusal of(Reason reason) {
        return new FileRefusal(reason, Map.of());
    }

    /**
     * A refusal that names a column.
     *
     * @param reason why the file was refused
     * @param detail the detail's name, {@code column} or {@code header}
     * @param name the column or header it names
     * @return the refusal
     */
    static FileRefusal naming(Reason reason, String detail, String name) {
        return new FileRefusal(reason, Map.of(detail, name));
    }

    /**
     * The public problem code of the reason.
     *
     * @return the code
     */
    public String code() {
        return reason.code();
    }

    /** Why a file is refused before any row is read (ADR-086). */
    public enum Reason {
        /** The file is larger than the 5 MB limit (NFR-37). */
        TOO_LARGE("IMPORT_FILE_TOO_LARGE"),
        /** The bytes start with the zip signature, so the file is a workbook; Excel is not in the Alpha. */
        WORKBOOK("IMPORT_FILE_IS_A_WORKBOOK"),
        /** The bytes carry a UTF-16 byte order mark or a NUL byte (FR-314). */
        FORBIDDEN_BYTES("IMPORT_FILE_HAS_FORBIDDEN_BYTES"),
        /** The bytes do not decode as strict UTF-8 (FR-209); Windows-1255 is not in the Alpha. */
        NOT_UTF8("IMPORT_FILE_NOT_UTF8"),
        /** The bytes decode but are not a readable CSV, such as an unbalanced quote. */
        MALFORMED("IMPORT_FILE_MALFORMED"),
        /** The header names a column the alias table does not know (FR-309). */
        UNKNOWN_COLUMN("IMPORT_FILE_UNKNOWN_COLUMN"),
        /** The header names one column twice, whichever two aliases it came under (FR-309). */
        REPEATED_COLUMN("IMPORT_FILE_REPEATED_COLUMN"),
        /** The header lacks one of Table A.1's twelve columns (FR-309). */
        MISSING_COLUMN("IMPORT_FILE_MISSING_COLUMN"),
        /** The file holds a header but no data row. */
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
