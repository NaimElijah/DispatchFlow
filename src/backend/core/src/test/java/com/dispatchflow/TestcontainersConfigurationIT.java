package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.dockerjava.api.model.Ports.Binding;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * The throwaway PostgreSQL of the tests and {@code just core-run} is closed to other machines, as the
 * development stack's is (ADR-151): Docker publishes its port on the loopback address alone, and its
 * superuser's password is a new one for each container.
 */
@IntegrationTest
class TestcontainersConfigurationIT {

    /** The password Testcontainers gives the superuser of a container that sets none. */
    private static final String TESTCONTAINERS_DEFAULT_PASSWORD = "test";

    /** PostgreSQL's SQL state for a login whose password is wrong. */
    private static final String INVALID_PASSWORD = "28P01";

    @Autowired
    private PostgreSQLContainer postgresContainer;

    @Test
    void GivenTheTestsDatabase_WhenItsPortIsPublished_ThenOnlyTheLoopbackAddressHasIt() {
        List<String> publishedOn =
                postgresContainer.getContainerInfo().getNetworkSettings().getPorts().getBindings().values().stream()
                        .flatMap(Arrays::stream)
                        .map(Binding::getHostIp)
                        .toList();

        assertThat(publishedOn).containsExactly("127.0.0.1");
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
        try (PostgreSQLContainer another = TestcontainersConfiguration.postgres(new DatabaseRoles())) {
            assertThat(another.getPassword()).isNotEqualTo(postgresContainer.getPassword());
        }
    }
}
