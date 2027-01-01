package com.dispatchflow.orders.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.LocalTime;
import org.hibernate.metamodel.spi.ValueAccess;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Orders' one embeddable instantiator: it rebuilds a stored {@link DailyWindow} through the rule
 * that checked it, so a stored window a since-tightened rule refuses is a {@link StoredStateInvalid}
 * incident, not a user's refusal (ADR-126, ADR-127).
 */
class DailyWindowInstantiatorTest {

    private static final LocalTime NINE = LocalTime.of(9, 0);
    private static final LocalTime FIVE_PM = LocalTime.of(17, 0);

    @Test
    void GivenAStoredDailyWindow_WhenRebuilt_ThenItIsTheWindowStored() {
        assertThat(new DailyWindowInstantiator().instantiate(storedValues(FIVE_PM, NINE)))
                .isEqualTo(DailyWindow.of(NINE, FIVE_PM));
    }

    @Test
    void GivenAStoredDailyWindowThatEndsBeforeItStarts_WhenRebuilt_ThenStoredStateInvalidNamesIt() {
        assertThatThrownBy(() -> new DailyWindowInstantiator().instantiate(storedValues(NINE, FIVE_PM)))
                .isInstanceOfSatisfying(
                        StoredStateInvalid.class,
                        invalid -> assertThat(invalid.subject()).isEqualTo("DailyWindow"));
    }

    @Test
    void GivenAStoredDailyWindowMissingItsEnd_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> new DailyWindowInstantiator().instantiate(storedValues(null, NINE)))
                .isInstanceOf(StoredStateInvalid.class);
    }

    /** Stored values in the alphabetical order of the attributes' names, as Hibernate hands them. */
    private static ValueAccess storedValues(@Nullable Object... values) {
        return () -> values;
    }
}
