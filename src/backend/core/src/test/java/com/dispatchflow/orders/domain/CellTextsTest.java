package com.dispatchflow.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What an unreadable row keeps of its cells to show (FR-420, ADR-228). */
class CellTextsTest {

    @Test
    void GivenCellsWithSpacesAndBlanks_WhenKept_ThenEachFilledOneIsTrimmedAndABlankOneIsLeftOut() {
        CellTexts texts = new CellTexts(
                Map.of(ImportColumn.WEIGHT_KG, " 12 kg ", ImportColumn.PHONE, "  ", ImportColumn.DATE, ""));

        assertThat(texts.byColumn()).containsExactly(entry(ImportColumn.WEIGHT_KG, "12 kg"));
    }

    @Test
    void GivenTheCellsChangeAfterwards_WhenRead_ThenTheKeptTextsDoNot() {
        Map<ImportColumn, String> cells = new EnumMap<>(Map.of(ImportColumn.ADDRESS, "הרצל 5, באר שבע"));
        CellTexts texts = new CellTexts(cells);

        cells.put(ImportColumn.ADDRESS, "הרצל 6, באר שבע");

        assertThat(texts.byColumn()).containsExactly(entry(ImportColumn.ADDRESS, "הרצל 5, באר שבע"));
    }

    @Test
    void GivenCellTexts_WhenPrinted_ThenNoTextShows() {
        CellTexts texts = new CellTexts(Map.of(ImportColumn.CUSTOMER_NAME, "דנה לוי"));

        assertThat(texts).hasToString("CellTexts[redacted]");
    }
}
