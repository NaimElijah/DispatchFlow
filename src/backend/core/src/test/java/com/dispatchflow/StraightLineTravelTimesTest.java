package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link StraightLineTravelTimes}: a whole matrix, zero on its diagonal, in metres and seconds alike. */
class StraightLineTravelTimesTest {

    private static final GeoPoint DEPOT = GeoPoint.of(31.2520, 34.7915);
    private static final GeoPoint ONE_KILOMETRE_NORTH = GeoPoint.of(31.2520 + 1_000 / 111_195.0, 34.7915);

    @Test
    void GivenTwoPoints_WhenAMatrixIsAsked_ThenItHoldsEveryPairRowByRowWithZeroOnTheDiagonal() {
        TravelMatrix matrix = new StraightLineTravelTimes().between(List.of(DEPOT, ONE_KILOMETRE_NORTH));

        assertThat(matrix.locations()).containsExactly(DEPOT, ONE_KILOMETRE_NORTH);
        assertThat(matrix.metres()).hasSize(4);
        assertThat(matrix.metres().get(0)).isZero();
        assertThat(matrix.metres().get(3)).isZero();
        assertThat(matrix.metres().get(1)).isCloseTo(1_000, within(2));
        assertThat(matrix.metres().get(2)).isEqualTo(matrix.metres().get(1));
        // 1,000 metres at 30 km/h take 120 seconds.
        assertThat(matrix.seconds().get(1)).isCloseTo(120, within(1));
    }
}
