package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Planning's OSRM adapter against a real OSRM, on a road map written by hand for it (#178, TS §17.1):
 * {@code osrm/test-roads.osm}, whose streets give every pair its own answer, known from the file. The
 * container prepares the map as {@code just data} prepares Be'er Sheva's, then serves it. The failures
 * OSRM can't be made to show here, a refused connection, a timeout, a broken answer, are {@link
 * OsrmTravelTimesTest}'s, against a stub.
 */
@Testcontainers
class OsrmTravelTimesIT {

    /** The root justfile's osrm_image; {@code just infra-check} fails when the two differ. */
    private static final DockerImageName OSRM_IMAGE =
            DockerImageName.parse("ghcr.io/project-osrm/osrm-backend:26.11.0-debian");

    private static final String MAP = "osrm/test-roads.osm";

    /** Where the map goes: the one folder the unprivileged user may write the prepared files to. */
    private static final String IN_THE_CONTAINER = "/tmp/test-roads.osm";

    private static final int OSRM_PORT = 5000;

    /** Three points, so a call of four is OSRM's own refusal, {@code TooBig}. */
    private static final String MAX_TABLE_SIZE = "3";

    /** nobody, as the stack's osrm service runs: the image runs as root otherwise. */
    private static final String NOBODY = "65534:65534";

    private static final int READ_ONLY_FOR_OTHERS = 0644;

    /** The map's corners as the file numbers them. */
    private static final GeoPoint CORNER_1 = GeoPoint.of(31.25, 34.79);

    private static final GeoPoint CORNER_2 = GeoPoint.of(31.25, 34.8);
    private static final GeoPoint CORNER_3 = GeoPoint.of(31.25, 34.815);
    private static final GeoPoint CORNER_4 = GeoPoint.of(31.262, 34.8);

    /** On the street joined to nothing. */
    private static final GeoPoint CORNER_5 = GeoPoint.of(31.27, 34.83);

    @Container
    @SuppressWarnings("resource") // The extension stops it after the class.
    private static final GenericContainer<?> osrm = new GenericContainer<>(OSRM_IMAGE)
            .withCopyFileToContainer(MountableFile.forClasspathResource(MAP, READ_ONLY_FOR_OTHERS), IN_THE_CONTAINER)
            .withCreateContainerCmdModifier(command -> command.withUser(NOBODY))
            // OSRM writes every request, every coordinate in it, to its log unless this exists (NFR-19).
            .withEnv("DISABLE_ACCESS_LOGGING", "1")
            .withWorkingDirectory("/tmp")
            .withCommand(
                    "sh",
                    "-c",
                    "osrm-extract -p /opt/car.lua test-roads.osm"
                            + " && osrm-contract test-roads.osrm"
                            + " && exec osrm-routed --algorithm ch --max-table-size " + MAX_TABLE_SIZE
                            + " test-roads.osrm")
            .withExposedPorts(OSRM_PORT)
            .waitingFor(Wait.forHttp("/nearest/v1/driving/34.79,31.25").forStatusCode(200));

    private static OsrmTravelTimes adapter() {
        String baseUrl = "http://" + osrm.getHost() + ":" + osrm.getMappedPort(OSRM_PORT);
        return new OsrmTravelTimes(new OsrmClient(new OsrmConnection(new MockEnvironment()
                .withProperty(OsrmConnection.BASE_URL, baseUrl)
                .withProperty(OsrmConnection.TIMEOUT, "10s"))));
    }

    @Test
    void GivenThreePointsOnTheHandWrittenMap_WhenBetween_ThenRowMajorSecondsAndMetresWithAZeroDiagonal() {
        TravelMatrix matrix = adapter().between(List.of(CORNER_1, CORNER_3, CORNER_4));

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
        assertThat(matrix.locations()).containsExactly(CORNER_1, CORNER_3, CORNER_4);
    }

    @Test
    void GivenOsrmAnswersNull_WhenBetween_ThenNoRouteInBothLists() {
        TravelMatrix matrix = adapter().between(List.of(CORNER_1, CORNER_5));

        assertThat(matrix.seconds()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
        assertThat(matrix.metres()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
    }

    @Test
    void GivenACodeOtherThanOk_WhenBetween_ThenRoadNetworkUnavailableWithTheCode() {
        Throwable thrown = catchThrowable(() -> adapter().between(List.of(CORNER_1, CORNER_2, CORNER_3, CORNER_4)));

        assertThat(thrown).isInstanceOf(RoadNetworkUnavailable.class).hasMessage("OSRM answered 400 TooBig");
    }
}
