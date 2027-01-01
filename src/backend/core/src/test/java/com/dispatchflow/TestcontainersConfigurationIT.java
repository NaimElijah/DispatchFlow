package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports.Binding;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The containers of the tests and {@code just core-run} are closed to other machines, as the
 * development stack's are (ADR-151): Docker publishes their ports on the loopback address alone, those
 * of Testcontainers' own clean-up container included, and the throwaway PostgreSQL's superuser gets a
 * new password for each container.
 */
@IntegrationTest
class TestcontainersConfigurationIT {

    /** The password Testcontainers gives the superuser of a container that sets none. */
    private static final String TESTCONTAINERS_DEFAULT_PASSWORD = "test";

    /** PostgreSQL's SQL state for a login whose password is wrong. */
    private static final String INVALID_PASSWORD = "28P01";

    /** The name Testcontainers gives this run's Ryuk, which removes the run's containers as it ends. */
    private static final String CLEAN_UP_CONTAINER_NAME = "testcontainers-ryuk-" + DockerClientFactory.SESSION_ID;

    @Autowired
    private PostgreSQLContainer postgresContainer;

    @Test
    void GivenTheTestsDatabase_WhenItsPortIsPublished_ThenOnlyTheLoopbackAddressHasIt() {
        assertThat(addressesPublishedBy(postgresContainer.getContainerInfo())).containsExactly("127.0.0.1");
    }

    @Test
    void GivenTheTestsCleanUpContainer_WhenItsPortIsPublished_ThenOnlyTheLoopbackAddressHasIt() {
        InspectContainerResponse cleanUpContainer = DockerClientFactory.instance()
                .client()
                .inspectContainerCmd(CLEAN_UP_CONTAINER_NAME)
                .exec();

        assertThat(addressesPublishedBy(cleanUpContainer)).containsExactly("127.0.0.1");
    }

    @Test
    void GivenAContainerThatNamesItsPort_WhenItsPortIsPublished_ThenItKeepsThatPortOnTheLoopbackAddress() {
        CreateContainerCmd neverRun = DockerClientFactory.instance()
                .client()
                .createContainerCmd("any-image")
                .withHostConfig(HostConfig.newHostConfig().withPortBindings(PortBinding.parse("15432:5432")));

        HostConfig published = new LoopbackPortPublisher().modify(neverRun).getHostConfig();

        assertThat(published.getPortBindings().getBindings().get(ExposedPort.tcp(5432)))
                .containsExactly(new Binding("127.0.0.1", "15432"));
    }

    @Test
    void GivenTheTestsDatabase_WhenItsSuperuserLogsInWithTestcontainersDefaultPassword_ThenItIsRefused() {
        assertThatThrownBy(() -> DriverManager.getConnection(
                                postgresContainer.getJdbcUrl(),
                                postgresContainer.getUsername(),
                                TESTCONTAINERS_DEFAULT_PASSWORD)
                        .close())
                .isInstanceOfSatisfying(
                        SQLException.class,
                        refused -> assertThat(refused.getSQLState()).isEqualTo(INVALID_PASSWORD));
    }

    @Test
    void GivenTheTestsDatabase_WhenAnotherOneIsBuilt_ThenItsSuperuserHasAnotherPassword() {
        try (PostgreSQLContainer another = TestcontainersConfiguration.buildPostgresContainer(new DatabaseRoles())) {
            assertThat(another.getPassword()).isNotEqualTo(postgresContainer.getPassword());
        }
    }

    /** Each address of this machine that Docker publishes one of the container's ports on. */
    private static List<String> addressesPublishedBy(InspectContainerResponse container) {
        return container.getNetworkSettings().getPorts().getBindings().values().stream()
                .flatMap(Arrays::stream)
                .map(Binding::getHostIp)
                .toList();
    }
}
