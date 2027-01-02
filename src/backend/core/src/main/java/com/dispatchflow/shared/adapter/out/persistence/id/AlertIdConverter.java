package com.dispatchflow.shared.adapter.out.persistence.id;

import com.dispatchflow.shared.AlertId;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.UUID;

/**
 * Stores an {@link AlertId} that points to another aggregate as its {@code uuid}. A root's own
 * key is a plain {@code UUID} field, which no converter touches (ADR-126).
 */
@Converter(autoApply = true)
public final class AlertIdConverter extends StoredValueConverter<AlertId, UUID> {

    /** Creates the converter, which Hibernate does once. */
    public AlertIdConverter() {
        super(AlertId.class, AlertId::value, AlertId::of);
    }
}
