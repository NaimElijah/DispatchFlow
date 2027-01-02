package com.dispatchflow.shared.adapter.out.persistence.id;

import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.UUID;

/**
 * Stores a {@link StopId} attribute, which refers to a stop, as its {@code uuid}. An
 * entity's own key is a plain {@code UUID} field, which no converter touches (ADR-126).
 */
@Converter(autoApply = true)
public final class StopIdConverter extends StoredValueConverter<StopId, UUID> {

    /** Creates the converter, which Hibernate does once. */
    public StopIdConverter() {
        super(StopId.class, StopId::value, StopId::of);
    }
}
