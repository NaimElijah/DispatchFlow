package com.dispatchflow.orders.adapter.in.web.importfile;

import com.dispatchflow.orders.domain.ImportColumn;
import java.util.Collections;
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
 * name back once the template download is built.
 *
 * <p>A header is matched after trimming and lower-casing in {@link Locale#ROOT}, so {@code Address}
 * and {@code address} are one name; Hebrew is unaffected by case. The Hebrew aliases include DL §17's
 * ubiquitous terms — <em>Delivery date</em> (תאריך חלוקה) and <em>Leave-at-door order</em> (השארה ליד
 * הדלת) — which the screens use, beside the shorter everyday forms a company file is likely to carry.
 */
final class ColumnAliases {

    /**
     * The twelve columns the ARD's Table A.1 holds, which a file must name (FR-309). The other six
     * are optional, so a file in Table A.1's format imports without them. An {@code EnumSet} iterates
     * in {@link ImportColumn}'s declaration order, whatever order it is built in, so the reader's
     * missing-column check reports the first missing column in that order; it is unmodifiable, and
     * not {@code Set.copyOf}, whose iteration order is unspecified.
     */
    static final Set<ImportColumn> MANDATORY = Collections.unmodifiableSet(EnumSet.of(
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
            ImportColumn.REFERENCE));

    private static final Map<String, ImportColumn> BY_HEADER = buildTable();

    private ColumnAliases() {}

    /**
     * Resolves a header name to its column.
     *
     * @param header the header name as it appears in the file
     * @return the column it names, or empty when the name is unknown
     */
    static Optional<ImportColumn> findColumn(String header) {
        return Optional.ofNullable(BY_HEADER.get(normalize(header)));
    }

    private static String normalize(String header) {
        return header.strip().toLowerCase(Locale.ROOT);
    }

    private static Map<String, ImportColumn> buildTable() {
        Map<String, ImportColumn> table = new HashMap<>();
        // Every column by its canonical name (ADR-086).
        for (ImportColumn column : ImportColumn.values()) {
            addAlias(table, column.columnName(), column);
        }
        // Table A.1's headers that differ from the canonical name; address, phone and date don't.
        addAlias(table, "ref", ImportColumn.REFERENCE);
        addAlias(table, "name", ImportColumn.CUSTOMER_NAME);
        addAlias(table, "from", ImportColumn.WINDOW_START);
        addAlias(table, "to", ImportColumn.WINDOW_END);
        addAlias(table, "kg", ImportColumn.WEIGHT_KG);
        addAlias(table, "litres", ImportColumn.VOLUME_L);
        addAlias(table, "min", ImportColumn.SERVICE_MIN);
        addAlias(table, "pri", ImportColumn.PRIORITY);
        addAlias(table, "door", ImportColumn.LEAVE_AT_DOOR);
        // The Hebrew aliases: DL §17's terms and the everyday short forms.
        addAlias(table, "שם לקוח", ImportColumn.CUSTOMER_NAME);
        addAlias(table, "כתובת", ImportColumn.ADDRESS);
        addAlias(table, "טלפון", ImportColumn.PHONE);
        addAlias(table, "תאריך חלוקה", ImportColumn.DATE);
        addAlias(table, "תאריך", ImportColumn.DATE);
        addAlias(table, "חלון פתיחה", ImportColumn.WINDOW_START);
        addAlias(table, "חלון סגירה", ImportColumn.WINDOW_END);
        addAlias(table, "משקל", ImportColumn.WEIGHT_KG);
        addAlias(table, "נפח", ImportColumn.VOLUME_L);
        addAlias(table, "זמן שירות", ImportColumn.SERVICE_MIN);
        addAlias(table, "עדיפות", ImportColumn.PRIORITY);
        addAlias(table, "השארה ליד הדלת", ImportColumn.LEAVE_AT_DOOR);
        addAlias(table, "השאר בדלת", ImportColumn.LEAVE_AT_DOOR);
        addAlias(table, "אסמכתא", ImportColumn.REFERENCE);
        addAlias(table, "הערה", ImportColumn.DELIVERY_NOTE);
        addAlias(table, "קומה", ImportColumn.FLOOR);
        addAlias(table, "דירה", ImportColumn.APARTMENT);
        addAlias(table, "קוד כניסה", ImportColumn.ENTRANCE_CODE);
        addAlias(table, "שם נמען", ImportColumn.RECIPIENT_NAME);
        addAlias(table, "טלפון נמען", ImportColumn.RECIPIENT_PHONE);
        return Map.copyOf(table);
    }

    private static void addAlias(Map<String, ImportColumn> table, String header, ImportColumn column) {
        ImportColumn clash = table.put(normalize(header), column);
        if (clash != null && clash != column) {
            throw new IllegalStateException("the alias '" + header + "' names two columns");
        }
    }
}
