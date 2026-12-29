package com.dispatchflow.orders.adapter.out.persistence.converter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.CellTexts;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.shared.StoredStateInvalid;
import jakarta.persistence.Converter;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** How an unreadable row's cell texts are stored, and what a damaged column says of itself (ADR-228). */
class CellTextsConverterTest {

    private final CellTextsConverter converter = new CellTextsConverter();

    @Test
    void GivenCellTexts_WhenStoredAndReadBack_ThenTheyAreOneObjectInColumnOrderThatReadsBackTheSame() {
        CellTexts texts = new CellTexts(Map.of(
                ImportColumn.WEIGHT_KG,
                "12 \"kg\"",
                ImportColumn.CUSTOMER_NAME,
                "דנה לוי",
                ImportColumn.DATE,
                "32/1/27"));

        String stored = converter.convertToDatabaseColumn(texts);

        assertThat(stored).isEqualTo("""
                {"CUSTOMER_NAME":"דנה לוי","DATE":"32/1/27","WEIGHT_KG":"12 \\"kg\\""}""");
        assertThat(converter.convertToEntityAttribute(stored)).isEqualTo(texts);
    }

    @Test
    void GivenANullAttributeOrColumn_WhenConverted_ThenItStaysNull() {
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "SECRET",
                "[\"SECRET\"]",
                "{\"ADDRESS\":\"SECRET\"",
                "{\"ADDRESS\":\"SECRET\"} {}",
                "{\"SECRET\":\"5\"}",
                "{\"ADDRESS\":\"SECRET\",\"ADDRESS\":\"SECRET 2\"}",
                "{\"ADDRESS\":{\"street\":\"SECRET\"}}",
                "{\"ADDRESS\":null}",
                "{\"WEIGHT_KG\":12}"
            })
    void GivenADamagedColumn_WhenRead_ThenStoredStateInvalidWithoutQuotingIt(String damaged) {
        assertThatThrownBy(() -> converter.convertToEntityAttribute(damaged))
                .isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
                    assertThat(invalid.subject()).isEqualTo("CellTexts");
                    assertThat(invalid.detail()).isEqualTo("a stored row's cell texts are not well formed");
                })
                .hasNoCause();
    }

    @Test
    void GivenTheConverter_WhenItsDeclarationIsRead_ThenItIsAutoApplied() {
        assertThat(CellTextsConverter.class.getAnnotation(Converter.class).autoApply())
                .isTrue();
    }
}
