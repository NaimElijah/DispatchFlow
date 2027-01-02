package com.dispatchflow.shared.adapter.out.persistence.id;

import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.UUID;

/**
 * Stores a {@link RouteId} attribute, which refers to a route, as its {@code uuid}. An
 * entity's own key is a plain {@code UUID} field, which no converter touches (ADR-126).
 */
@Converter(autoApply = true)
public final class RouteIdConverter extends StoredValueConverter<RouteId, UUID> {

    /** Creates the converter, which Hibernate does once. */
    public RouteIdConverter() {
        super(RouteId.class, RouteId::value, RouteId::of);
    }
}
