package com.dispatchflow.planning.adapter.out.osrm;

import com.dispatchflow.shared.GeoPoint;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * A real OSRM on {@code osrm/test-roads.osm}, the road map written by hand for Planning's OSRM tests
 * (#178, #221, TS §17.1). The container prepares the map as {@code just data} prepares Be'er Sheva's,
 * then serves it. Six corners: a two-way street 1-2-3, a one-way street from 2 to 4, a two-way street
 * 4-3, and 5-6, joined to nothing.
 */
final class TestRoadsOsrm {

    /** The root justfile's osrm_image; {@code just infra-check} fails when the two differ. */
    static final DockerImageName OSRM_IMAGE = DockerImageName.parse("ghcr.io/project-osrm/osrm-backend:26.11.0-debian");

    /** The map's corners as the file numbers them. */
    static final GeoPoint CORNER_1 = GeoPoint.of(31.25, 34.79);

    static final GeoPoint CORNER_2 = GeoPoint.of(31.25, 34.8);
    static final GeoPoint CORNER_3 = GeoPoint.of(31.25, 34.815);
    static final GeoPoint CORNER_4 = GeoPoint.of(31.262, 34.8);

    /** On the street joined to nothing. */
    static final GeoPoint CORNER_5 = GeoPoint.of(31.27, 34.83);

    private static final String MAP = "osrm/test-roads.osm";

    /** Where the map goes: the one folder the unprivileged user may write the prepared files to. */
    private static final String IN_THE_CONTAINER = "/tmp/test-roads.osm";

    private static final int OSRM_PORT = 5000;

    /** Three points, so a table call of four is OSRM's own refusal, {@code TooBig}. */
    private static final String MAX_TABLE_SIZE = "3";

    /** nobody, as the stack's osrm service runs: the image runs as root otherwise. */
    private static final String NOBODY = "65534:65534";

    private static final int READ_ONLY_FOR_OTHERS = 0644;

    private TestRoadsOsrm() {}

    /**
     * A container that serves the map once it starts.
     *
     * @return the container, not yet started: the test class's {@code @Container} field starts it
     */
    @SuppressWarnings("resource") // The caller's extension stops it.
    static GenericContainer<?> container() {
        return new GenericContainer<>(OSRM_IMAGE)
                .withCopyFileToContainer(
                        MountableFile.forClasspathResource(MAP, READ_ONLY_FOR_OTHERS), IN_THE_CONTAINER)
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
    }

    /**
     * A client of the started container.
     *
     * @param osrm the container, started
     * @return a client that asks it, waiting 10 seconds at most
     */
    static OsrmClient clientOf(GenericContainer<?> osrm) {
        String baseUrl = "http://" + osrm.getHost() + ":" + osrm.getMappedPort(OSRM_PORT);
        return new OsrmClient(new OsrmConnection(new MockEnvironment()
                .withProperty(OsrmConnection.BASE_URL, baseUrl)
                .withProperty(OsrmConnection.TIMEOUT, "10s")));
    }
}
