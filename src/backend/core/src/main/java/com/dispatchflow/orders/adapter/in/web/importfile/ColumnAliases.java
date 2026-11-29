package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.ImportColumn;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The one alias table (ADR-086, FR-84): every accepted header name, in its canonical English form,
 * in the English aliases of the ARD's Table A.1, or in Hebrew, mapped to its {@link ImportColumn}.
 * The file reader resolves a header through it, and the import template (FR-84) writes a canonical
 * name back.
 *
 * <p>A header is matched after trimming and lower-casing in {@link Locale#ROOT}, so {@code Address}
 * and {@code address} are one name; Hebrew is unaffected by case. The Hebrew aliases below are this
 * pull request's proposal, to be confirmed with the team; no Alpha demo file uses them, because the
 * synthetic days write Table A.1's English headers (#159, #179).
 */
final class ColumnAliases {

    /**
     * The twelve columns the ARD's Table A.1 holds, which a file must name (FR-309). The other six
     * are optional, so a file in Table A.1's format imports without them.
     */
    static final Set<ImportColumn> MANDATORY = EnumSet.of(
            ImportColumn.REFERENCE,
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
            ImportColumn.LEAVE_AT_DOOR);

    private static final Map<String, ImportColumn> BY_HEADER = buildTable();

    private ColumnAliases() {}

    /**
     * Resolves a header name to its column.
     *
     * @param header the header name as it appears in the file
     * @return the column it names, or empty when the name is unknown
     */
    static Optional<ImportColumn> resolve(String header) {
        return Optional.ofNullable(BY_HEADER.get(normalize(header)));
    }

    private static String normalize(String header) {
        return header.strip().toLowerCase(Locale.ROOT);
    }

    private static Map<String, ImportColumn> buildTable() {
        Map<String, ImportColumn> table = new HashMap<>();
        // Every column by its canonical name (ADR-086).
        for (ImportColumn column : ImportColumn.values()) {
            put(table, column.columnName(), column);
        }
        // Table A.1's twelve headers, the English aliases (#141); the others are their own name.
        put(table, "ref", ImportColumn.REFERENCE);
        put(table, "name", ImportColumn.CUSTOMER_NAME);
        put(table, "from", ImportColumn.WINDOW_START);
        put(table, "to", ImportColumn.WINDOW_END);
        put(table, "kg", ImportColumn.WEIGHT_KG);
        put(table, "litres", ImportColumn.VOLUME_L);
        put(table, "min", ImportColumn.SERVICE_MIN);
        put(table, "pri", ImportColumn.PRIORITY);
        put(table, "door", ImportColumn.LEAVE_AT_DOOR);
        // The Hebrew aliases (this pull request's proposal).
        put(table, "שם לקוח", ImportColumn.CUSTOMER_NAME);
        put(table, "כתובת", ImportColumn.ADDRESS);
        put(table, "טלפון", ImportColumn.PHONE);
        put(table, "תאריך", ImportColumn.DATE);
        put(table, "חלון פתיחה", ImportColumn.WINDOW_START);
        put(table, "חלון סגירה", ImportColumn.WINDOW_END);
        put(table, "משקל", ImportColumn.WEIGHT_KG);
        put(table, "נפח", ImportColumn.VOLUME_L);
        put(table, "זמן שירות", ImportColumn.SERVICE_MIN);
        put(table, "עדיפות", ImportColumn.PRIORITY);
        put(table, "השאר בדלת", ImportColumn.LEAVE_AT_DOOR);
        put(table, "אסמכתא", ImportColumn.REFERENCE);
        put(table, "הערה", ImportColumn.DELIVERY_NOTE);
        put(table, "קומה", ImportColumn.FLOOR);
        put(table, "דירה", ImportColumn.APARTMENT);
        put(table, "קוד כניסה", ImportColumn.ENTRANCE_CODE);
        put(table, "שם נמען", ImportColumn.RECIPIENT_NAME);
        put(table, "טלפון נמען", ImportColumn.RECIPIENT_PHONE);
        return Map.copyOf(table);
    }

    private static void put(Map<String, ImportColumn> table, String header, ImportColumn column) {
        ImportColumn clash = table.put(normalize(header), column);
        if (clash != null && clash != column) {
            throw new IllegalStateException("the alias '" + header + "' names two columns");
        }
    }
}
