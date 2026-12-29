package com.dispatchflow.orders.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Rebuilding a location from a customer's stored columns, as the customer and the module's views
 * both do (ADR-178 decision 3): each valid combination gives its location, and every other is an
 * incident, never a user-facing refusal.
 */
class LocationTest {

    private static final GeoPoint POINT = GeoPoint.of(31.25, 34.79);

    @Test
    void GivenAStoredMissingLocation_WhenRebuilt_ThenItIsMissing() {
        assertThat(Location.ofStored("MISSING", null, null)).isEqualTo(new Location.Missing());
    }

    @Test
    void GivenAStoredGeocodedLocation_WhenRebuilt_ThenItKeepsItsPointAndQuality() {
        assertThat(Location.ofStored("GEOCODED", POINT, MatchQuality.PARTIAL))
                .isEqualTo(new Location.Geocoded(POINT, MatchQuality.PARTIAL));
    }

    @Test
    void GivenAStoredHandPlacedLocation_WhenRebuilt_ThenItKeepsItsPoint() {
        assertThat(Location.ofStored("HAND_PLACED", POINT, null)).isEqualTo(new Location.HandPlaced(POINT));
    }

    static Stream<Arguments> damagedColumns() {
        return Stream.of(
                Arguments.of("MISSING", POINT, null),
                Arguments.of("MISSING", null, MatchQuality.EXACT),
                Arguments.of("GEOCODED", null, MatchQuality.EXACT),
                Arguments.of("GEOCODED", POINT, null),
                Arguments.of("HAND_PLACED", null, null),
                Arguments.of("HAND_PLACED", POINT, MatchQuality.EXACT),
                Arguments.of("GUESSED", POINT, null));
    }

    @ParameterizedTest(name = "{0}, point {1}, quality {2}")
    @MethodSource("damagedColumns")
    void GivenStoredColumnsThatFitNoLocation_WhenRebuilt_ThenStoredStateInvalid(
            String kind, @Nullable GeoPoint point, @Nullable MatchQuality quality) {
        assertThatThrownBy(() -> Location.ofStored(kind, point, quality))
                .isInstanceOfSatisfying(
                        StoredStateInvalid.class,
                        invalid -> assertThat(invalid.subject()).isEqualTo("Location"));
    }
}
