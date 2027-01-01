package com.dispatchflow.planning.application.port.out;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Registers {@link StraightLineTravelTimes} for everything that uses {@code
 * TestcontainersConfiguration}, which imports this class: the integration tests that use that
 * configuration, and {@code just core-run}. It is primary, so it wins over main code's {@code
 * OsrmTravelTimes}, and among the tests only the OSRM adapters' own need a road network.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TravelTimesTestConfiguration {

    /**
     * The tests' travel times.
     *
     * @return straight-line times at a fixed speed, typed as the fake, so a test can read its calls
     */
    @Bean
    @Primary
    StraightLineTravelTimes straightLineTravelTimes() {
        return new StraightLineTravelTimes();
    }
}
