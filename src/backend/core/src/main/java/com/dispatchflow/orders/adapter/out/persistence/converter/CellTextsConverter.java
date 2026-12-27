package com.dispatchflow.orders.adapter.out.persistence.converter;

import com.dispatchflow.orders.domain.CellTexts;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.EnumMap;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Stores an unreadable import row's {@link CellTexts} as JSON text in one column (ADR-228): an
 * object whose every member is a column's name and its cell's text, such as {@code {"WEIGHT_KG": "12
 * kg"}}. Any other text is {@link StoredStateInvalid}, whose detail never quotes what is stored,
 * since it is personal data.
 */
@Converter(autoApply = true)
public final class CellTextsConverter extends StoredValueConverter<CellTexts, String> {

    private static final String NOT_WELL_FORMED = "a stored row's cell texts are not well formed";

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();

    /** Creates the converter, which Hibernate does once. */
    public CellTextsConverter() {
        super(CellTexts.class, CellTextsConverter::write, CellTextsConverter::read);
    }

    private static String write(CellTexts texts) {
        ObjectNode stored = JSON.createObjectNode();
        texts.byColumn().forEach((column, text) -> stored.put(column.name(), text));
        return JSON.writeValueAsString(stored);
    }

    private static CellTexts read(String stored) {
        JsonNode cells = parse(stored);
        if (!cells.isObject()) {
            throw new StoredStateInvalid(CellTexts.class, NOT_WELL_FORMED);
        }
        Map<ImportColumn, String> texts = new EnumMap<>(ImportColumn.class);
        for (Map.Entry<String, JsonNode> cell : cells.properties()) {
            if (!cell.getValue().isString()) {
                throw new StoredStateInvalid(CellTexts.class, NOT_WELL_FORMED);
            }
            texts.put(columnNamed(cell.getKey()), cell.getValue().stringValue());
        }
        return new CellTexts(texts);
    }

    private static JsonNode parse(String stored) {
        try {
            return JSON.readTree(stored);
        } catch (JacksonException malformed) {
            // Jackson's message quotes the stored text, which a log must not carry, so it is dropped.
            throw new StoredStateInvalid(CellTexts.class, NOT_WELL_FORMED);
        }
    }

    private static ImportColumn columnNamed(String name) {
        try {
            return ImportColumn.valueOf(name);
        } catch (IllegalArgumentException unknown) {
            // Its message quotes the stored name, which a damaged column may have filled with a cell's text.
            throw new StoredStateInvalid(CellTexts.class, NOT_WELL_FORMED);
        }
    }
}
