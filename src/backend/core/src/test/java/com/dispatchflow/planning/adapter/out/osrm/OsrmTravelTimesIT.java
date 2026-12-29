package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Planning's travel times against a real OSRM, on the road map {@link TestRoadsOsrm} serves (#178, TS
 * §17.1), whose streets give every pair its own answer, known from the file. The failures OSRM can't
 * be made to show here, a refused connection, a timeout, a broken answer, are {@link
 * OsrmTravelTimesTest}'s, against a stub.
 */
@Testcontainers
class OsrmTravelTimesIT {

    @Container
    @SuppressWarnings("resource") // The extension stops it after the class.
    private static final GenericContainer<?> osrm = TestRoadsOsrm.container();

    private static OsrmTravelTimes adapter() {
        return new OsrmTravelTimes(TestRoadsOsrm.clientOf(osrm));
    }

    @Test
    void GivenThreePointsOnTheHandWrittenMap_WhenBetween_ThenRowMajorSecondsAndMetresWithAZeroDiagonal() {
        TravelMatrix matrix =
                adapter().between(List.of(TestRoadsOsrm.CORNER_1, TestRoadsOsrm.CORNER_3, TestRoadsOsrm.CORNER_4));

        // Each street at 25 km/h: 1-2 is 952.8 m in 137.2 s, 2-3 1,429.2 m in 205.8 s, 2 to 4 (one-way)
        // 1,330.5 m in 191.6 s, and 4-3 1,952.1 m in 281.1 s. Each value is rounded up.
        assertThat(matrix.seconds())
                .containsExactly(
                        0, // 1 to 1
                        343, // 1 to 3: 1-2 and 2-3, 137.2 + 205.8
                        337, // 1 to 4: 1-2 and 2 to 4, 137.2 + 191.6, plus 7.3 for the turn at 2
                        343, // 3 to 1: the same streets back
                        0, // 3 to 3
                        282, // 3 to 4: 4-3, 281.1
                        625, // 4 to 1: 2 to 4 is one-way, so 4-3 and then 3-2-1, 281.1 + 343
                        282, // 4 to 3: 4-3, 281.1
                        0); // 4 to 4
        assertThat(matrix.metres())
                .containsExactly(
                        0, // 1 to 1
                        2_382, // 1 to 3: 952.8 + 1,429.2
                        2_284, // 1 to 4: 952.8 + 1,330.5
                        2_382, // 3 to 1
                        0, // 3 to 3
                        1_953, // 3 to 4: 1,952.1
                        4_335, // 4 to 1: 1,952.1 + 2,382, the way round
                        1_953, // 4 to 3
                        0); // 4 to 4
        assertThat(matrix.locations())
                .containsExactly(TestRoadsOsrm.CORNER_1, TestRoadsOsrm.CORNER_3, TestRoadsOsrm.CORNER_4);
    }

    @Test
    void GivenOsrmAnswersNull_WhenBetween_ThenNoRouteInBothLists() {
        TravelMatrix matrix = adapter().between(List.of(TestRoadsOsrm.CORNER_1, TestRoadsOsrm.CORNER_5));

        assertThat(matrix.seconds()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
        assertThat(matrix.metres()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
    }

    @Test
    void GivenACodeOtherThanOk_WhenBetween_ThenRoadNetworkUnavailableWithTheCode() {
        Throwable thrown = catchThrowable(() -> adapter()
                .between(List.of(
                        TestRoadsOsrm.CORNER_1,
                        TestRoadsOsrm.CORNER_2,
                        TestRoadsOsrm.CORNER_3,
                        TestRoadsOsrm.CORNER_4)));

        assertThat(thrown).isInstanceOf(RoadNetworkUnavailable.class).hasMessage("OSRM answered 400 TooBig");
    }
}
