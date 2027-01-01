package com.dispatchflow.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.ImportBatch.State;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Rebuilding a stored import state (ADR-178 decision 3). Orders' read adapter picks which imports
 * to answer for by the state {@code ofStored} rebuilds, so a stored name the code no longer knows
 * is a {@link StoredStateInvalid} incident, never a read that quietly finds nothing.
 */
class ImportBatchStateOfStoredTest {

    private static final Instant ENDED = Instant.parse("2027-01-10T08:30:00Z");

    @Test
    void GivenAnUnknownKind_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> State.ofStored("APPROVED", ENDED)).isInstanceOf(StoredStateInvalid.class);
    }

    @Test
    void GivenAPreviewWithAStateTime_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> State.ofStored("PREVIEWED", ENDED)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "DISCARDED", "EXPIRED"})
    void GivenAnEndedStateWithoutItsTime_WhenRebuilt_ThenStoredStateInvalid(String kind) {
        assertThatThrownBy(() -> State.ofStored(kind, null)).isInstanceOf(StoredStateInvalid.class);
    }

    @Test
    void GivenEachStoredKind_WhenRebuilt_ThenItsState() {
        assertThat(State.ofStored("PREVIEWED", null)).isEqualTo(new State.Previewed());
        assertThat(State.ofStored("CONFIRMED", ENDED)).isEqualTo(new State.Confirmed(ENDED));
        assertThat(State.ofStored("DISCARDED", ENDED)).isEqualTo(new State.Discarded(ENDED));
        assertThat(State.ofStored("EXPIRED", ENDED)).isEqualTo(new State.Expired(ENDED));
    }
}
