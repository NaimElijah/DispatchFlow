package com.dispatchflow.seed;

import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.orders.application.api.OrdersForDate;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import tools.jackson.databind.ObjectMapper;

/**
 * Registers the seed stand-ins {@link SeededFleetFacts} and {@link SeededOrdersForDate} for every
 * integration test and {@code just core-run}, which {@link
 * com.dispatchflow.TestcontainersConfiguration} imports (#113). The seed file is read once, here,
 * into one {@link SeedDay} the two stand-ins share.
 *
 * <p>Both stand-ins are primary, so they win over the production {@code FleetFactsService} and
 * {@code OrdersForDateService}, whose bodies throw until #210 and #211 build them, so Planning can
 * run the background solve of ARD §5.2 (FR-15 to FR-19) end to end before then. #210 and #211 delete
 * this configuration and its stand-ins with the seed file.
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

    /**
     * The orders-for-date stand-in.
     *
     * @param day the seeded day
     * @return the stand-in, primary over Customers &amp; Orders' own service
     */
    @Bean
    @Primary
    OrdersForDate seededOrdersForDate(SeedDay day) {
        return new SeededOrdersForDate(day);
    }
}
