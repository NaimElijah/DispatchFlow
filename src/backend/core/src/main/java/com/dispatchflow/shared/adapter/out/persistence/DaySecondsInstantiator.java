package com.dispatchflow.shared.adapter.out.persistence;

import com.dispatchflow.shared.DaySeconds;
import com.dispatchflow.shared.DeliveryDate;
import org.hibernate.metamodel.spi.ValueAccess;

/** Rebuilds a stored {@link DaySeconds} from its date and seconds columns (ADR-126). */
public final class DaySecondsInstantiator extends StoredEmbeddableInstantiator<DaySeconds> {

    private static final int DATE = 0;
    private static final int SECONDS = 1;

    /** Creates the instantiator. Hibernate makes one for each place that embeds the value. */
    public DaySecondsInstantiator() {
        super(DaySeconds.class);
    }

    @Override
    protected DaySeconds rebuild(ValueAccess values) {
        return DaySeconds.of(values.getValue(DATE, DeliveryDate.class), values.getValue(SECONDS, Long.class));
    }
}
