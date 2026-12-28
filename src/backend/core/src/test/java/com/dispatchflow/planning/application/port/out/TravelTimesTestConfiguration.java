package com.dispatchflow.planning.application.port.out;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Registers {@link StraightLineTravelTimes} for every integration test and {@code just core-run},
 * which {@code TestcontainersConfiguration} imports. It is primary, so it wins over main code's
 * OSRM adapter, and no test but that adapter's own needs a road network (#197, #178). It sits with Planning's other fakes, outside {@code seed/}, so the
 * tickets that replace the seeded facts don't delete it.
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
