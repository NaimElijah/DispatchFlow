package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.shared.GeoPoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The polyline decoder, on precision 10⁻⁶ as OSRM's {@code geometries=polyline6} writes it (TS §9).
 * A refusal never repeats the text, which holds customers' places (NFR-19).
 */
class PolylineDecoderTest {

    @Test
    void GivenAKnownPolyline6String_WhenDecoded_ThenItsPointsInOrder() {
        // Google's documented example, (38.5, -120.2), (40.7, -120.95), (43.252, -126.453), at six
        // decimal places, as the polyline libraries' own documentation encodes it.
        assertThat(PolylineDecoder.decode("_izlhA~rlgdF_{geC~ywl@_kwzCn`{nI"))
                .containsExactly(GeoPoint.of(38.5, -120.2), GeoPoint.of(40.7, -120.95), GeoPoint.of(43.252, -126.453));
    }

    @Test
    void GivenPointsNearBeerSheva_WhenDecoded_ThenLatitudeFirstAsOsrmWritesIt() {
        // 1, 2 and 4 of the hand-written test map: a step east, then a step north, with a zero between.
        assertThat(PolylineDecoder.decode("_djrz@_fljaA?_pR_mV?"))
                .containsExactly(GeoPoint.of(31.25, 34.79), GeoPoint.of(31.25, 34.8), GeoPoint.of(31.262, 34.8));
    }

    @Test
    void GivenAnEmptyString_WhenDecoded_ThenNoPoint() {
        assertThat(PolylineDecoder.decode("")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "_izlhA~rlgdF_{geC~ywl@_kwzCn`{n", // cut inside the last value
                "A", // a latitude with no longitude
                "_izlhA ~rlgdF", // a character far below the alphabet's
                ">??", // the character just below it, with a whole point's values after it
                "\u007f?", // a character above it
                "______??", // a value longer than any degree needs, with its longitude after it
                "_keqlD?" // latitude 91
            })
    void GivenATextThatIsNoPolyline_WhenDecoded_ThenRefusedNamingNoneOfIt(String text) {
        assertThatThrownBy(() -> PolylineDecoder.decode(text))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(PolylineDecoder.UNREADABLE)
                .hasNoCause();
    }
}
