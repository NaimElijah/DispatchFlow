package com.dispatchflow.planning.adapter.out.osrm;

import static com.dispatchflow.planning.adapter.out.osrm.TestRoadsOsrm.CORNER_1;
import static com.dispatchflow.planning.adapter.out.osrm.TestRoadsOsrm.CORNER_2;
import static com.dispatchflow.planning.adapter.out.osrm.TestRoadsOsrm.CORNER_3;
import static com.dispatchflow.planning.adapter.out.osrm.TestRoadsOsrm.CORNER_4;
import static com.dispatchflow.planning.adapter.out.osrm.TestRoadsOsrm.CORNER_5;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.shared.GeoPoint;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Planning's route shapes against a real OSRM, on the road map {@link TestRoadsOsrm} serves (#221, TS
 * §17.1). The map's streets are straight between its corners, so each line is the corners it drives
 * through, in order. The failures OSRM can't be made to show here are {@link OsrmRouteShapesTest}'s,
 * against a stub.
 */
@Testcontainers
class OsrmRouteShapesIT {

    @Container
    @SuppressWarnings("resource") // The extension stops it after the class.
    private static final GenericContainer<?> osrm = TestRoadsOsrm.container();

    private static OsrmRouteShapes adapter() {
        return new OsrmRouteShapes(TestRoadsOsrm.clientOf(osrm));
    }

    /**
     * The line as a map draws it. OSRM ends a leg on the point it snapped the waypoint to, and may
     * repeat it, at a stop and at the end, so a point straight after itself is left out.
     */
    private static List<GeoPoint> drawnLine(List<GeoPoint> waypoints) {
        List<GeoPoint> drawn = new ArrayList<>();
        for (GeoPoint point : adapter().along(waypoints).line()) {
            if (drawn.isEmpty() || !drawn.getLast().equals(point)) {
                drawn.add(point);
            }
        }
        return drawn;
    }

    @Test
    void GivenTwoCornersOnTheHandWrittenMap_WhenAlong_ThenALineAlongTheStreetsBetweenThem() {
        // 1-2, then the one-way street from 2 to 4.
        assertThat(drawnLine(List.of(CORNER_1, CORNER_4))).containsExactly(CORNER_1, CORNER_2, CORNER_4);
    }

    @Test
    void GivenTheWayBackAgainstTheOneWayStreet_WhenAlong_ThenTheLineGoesRoundIt() {
        // 4 can't drive to 2: 4-3, then 3-2-1.
        assertThat(drawnLine(List.of(CORNER_4, CORNER_1))).containsExactly(CORNER_4, CORNER_3, CORNER_2, CORNER_1);
    }

    @Test
    void GivenAStopBetween_WhenAlong_ThenTheLinePassesThroughItInOrder() {
        // 1-2-3, then 3-4 back up: 3 is the stop, though 1 to 4 would go by 2.
        assertThat(drawnLine(List.of(CORNER_1, CORNER_3, CORNER_4)))
                .containsExactly(CORNER_1, CORNER_2, CORNER_3, CORNER_4);
    }

    @Test
    void GivenAStopTheVehicleTurnsBackAt_WhenAlong_ThenTheLineTurnsBackThereAsTheTravelTimesCountIt() {
        // Forbidden to turn at 3, OSRM would drive on to 4 and back before it returns.
        assertThat(drawnLine(List.of(CORNER_1, CORNER_3, CORNER_1)))
                .containsExactly(CORNER_1, CORNER_2, CORNER_3, CORNER_2, CORNER_1);
    }

    @Test
    void GivenACornerOnAStreetJoinedToNothing_WhenAlong_ThenRoadNetworkUnavailableWithTheCodeOnly() {
        Throwable thrown = catchThrowable(() -> adapter().along(List.of(CORNER_1, CORNER_5)));

        assertThat(thrown).isInstanceOf(RoadNetworkUnavailable.class).hasMessage("OSRM answered 400 NoRoute");
    }
}
