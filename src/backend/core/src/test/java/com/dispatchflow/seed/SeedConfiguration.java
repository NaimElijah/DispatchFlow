package com.dispatchflow.seed;

import com.dispatchflow.fleet.application.api.FleetFacts;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.ObjectMapper;

/**
 * Registers the seed stand-in {@link SeededFleetFacts} for every integration test and {@code just
 * core-run}, which {@link com.dispatchflow.TestcontainersConfiguration} imports (#113). The seed
 * file is read once, here, into one {@link SeedDay}.
 *
 * <p>The stand-in is primary, so it wins over the production {@code FleetFactsService}, whose
 * bodies throw until #210 builds them, so Planning can run the background solve of ARD §5.2 (FR-15
 * to FR-19) end to end before then. The date's orders are the real ones, which Customers &amp;
 * Orders' {@code OrdersForDateService} reads from its tables (#211), so a test that solves places
 * its own. #210 deletes this configuration and its stand-in with the seed file.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SeedConfiguration {

    /**
     * The seeded day, read once from the classpath with the mapper Spring Boot provides.
     *
     * @param mapper the JSON mapper (Jackson 3)
     * @return the seeded day
     */
    @Bean
    SeedDay seedDay(ObjectMapper mapper) {
        return SeedDay.fromClasspath(mapper);
    }

    /**
     * The fleet facts stand-in.
     *
     * @param day the seeded day
     * @return the stand-in, primary over Fleet's own service
     */
    @Bean
    @Primary
    FleetFacts seededFleetFacts(SeedDay day) {
        return new SeededFleetFacts(day);
    }
}
