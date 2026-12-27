package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.PersonalData;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * The text of an unreadable import row's cells, as the file has it, so the dispatcher sees whose row
 * it is and what stands in the cell at fault (FR-420, ADR-228). A cell that failed its own check has
 * no domain value to show, so this is the one text the domain keeps without {@code PlainText}: it is
 * shown on the preview and nothing else. No rule reads it, no order or customer is made from it, and
 * no error, event or log line carries it.
 *
 * <p>A cell's text is kept without the spaces around it, and a blank cell is left out. It holds
 * names, phones, addresses and entrance codes, which are personal data, and goes when its preview's
 * rows go (FR-399).
 *
 * @param byColumn each filled cell's text, by its column, in the columns' declared order
 */
public record CellTexts(Map<ImportColumn, String> byColumn) implements PersonalData {

    /** No text: that of a row whose cells may have shifted, or whose every cell is blank. */
    public static final CellTexts NONE = new CellTexts(Map.of());

    /** Copies the filled cells, each without the spaces around it. */
    public CellTexts {
        Map<ImportColumn, String> filled = new EnumMap<>(ImportColumn.class);
        byColumn.forEach((column, text) -> {
            if (!text.isBlank()) {
                filled.put(column, text.strip());
            }
        });
        byColumn = Collections.unmodifiableMap(filled);
    }

    /**
     * A form that hides the texts, because they hold personal data.
     *
     * @return {@code CellTexts[redacted]}
     */
    @Override
    public String toString() {
        return "CellTexts[redacted]";
    }
}
