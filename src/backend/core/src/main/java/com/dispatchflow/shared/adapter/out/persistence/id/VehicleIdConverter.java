package com.dispatchflow.shared.adapter.out.persistence.id;

import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.adapter.out.persistence.StoredValueConverter;
import jakarta.persistence.Converter;
import java.util.UUID;

/**
 * Stores a {@link VehicleId} attribute, which refers to a vehicle, as its {@code uuid}. An
 * entity's own key is a plain {@code UUID} field, which no converter touches (ADR-126).
 */
@Converter(autoApply = true)
public final class VehicleIdConverter extends StoredValueConverter<VehicleId, UUID> {

    /** Creates the converter, which Hibernate does once. */
    public VehicleIdConverter() {
        super(VehicleId.class, VehicleId::value, VehicleId::of);
    }
}
