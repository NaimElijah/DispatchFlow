package com.dispatchflow.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.domain.Customer.State;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Rebuilding a stored customer state (ADR-178 decision 3, #196 review T6): {@code ofStored} runs
 * every check the root's load runs, so an unknown kind, a time that does not fit the kind, or a
 * state older than the customer is a {@link StoredStateInvalid} incident, never a user-facing
 * refusal.
 */
class CustomerStateOfStoredTest {

    private static final Instant CREATED = Instant.parse("2027-01-10T08:00:00Z");
    private static final Instant LATER = CREATED.plusSeconds(3600);

    @Test
    void GivenAnUnknownKind_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> State.ofStored("FROZEN", null, CREATED)).isInstanceOf(StoredStateInvalid.class);
    }

    @Test
    void GivenActiveWithAStateTime_WhenRebuilt_ThenStoredStateInvalid() {
        assertThatThrownBy(() -> State.ofStored("ACTIVE", LATER, CREATED)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RETIRED", "ANONYMIZED"})
    void GivenAStateWithoutItsTime_WhenRebuilt_ThenStoredStateInvalid(String kind) {
        assertThatThrownBy(() -> State.ofStored(kind, null, CREATED)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RETIRED", "ANONYMIZED"})
    void GivenAStateOlderThanTheCustomer_WhenRebuilt_ThenStoredStateInvalid(String kind) {
        assertThatThrownBy(() -> State.ofStored(kind, CREATED.minusSeconds(1), CREATED))
                .isInstanceOf(StoredStateInvalid.class);
    }

    @Test
    void GivenActiveWithNoTime_WhenRebuilt_ThenActive() {
        assertThat(State.ofStored("ACTIVE", null, CREATED)).isEqualTo(new State.Active());
    }

    @Test
    void GivenRetiredAtOrAfterCreation_WhenRebuilt_ThenRetired() {
        assertThat(State.ofStored("RETIRED", LATER, CREATED)).isEqualTo(new State.Retired(LATER));
    }
}
