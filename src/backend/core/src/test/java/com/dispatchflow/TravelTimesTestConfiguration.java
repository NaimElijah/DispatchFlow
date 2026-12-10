package com.dispatchflow;

import com.dispatchflow.planning.application.port.out.TravelTimes;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Registers {@link StraightLineTravelTimes} for every integration test and {@code just core-run},
 * which {@link TestcontainersConfiguration} imports. It is primary, so it wins over main code's
 * stand-in, which throws, and over #178's OSRM adapter once that lands, so no test but OSRM's own
 * needs a road network (#197). It sits outside {@code seed/}, so the tickets that replace the seeded
 * facts don't delete it.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TravelTimesTestConfiguration {

    /**
     * The tests' travel times.
     *
     * @return straight-line times at a fixed speed
     */
    @Bean
    @Primary
    TravelTimes straightLineTravelTimes() {
        return new StraightLineTravelTimes();
    }
}
