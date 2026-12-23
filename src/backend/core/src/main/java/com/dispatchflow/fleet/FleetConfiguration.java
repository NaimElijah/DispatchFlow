package com.dispatchflow.fleet;

import com.dispatchflow.fleet.application.service.FleetFactsService;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddDepotChange;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.register.AddVehicleChange;
import com.dispatchflow.fleet.application.service.register.ChangeDepot;
import com.dispatchflow.fleet.application.service.register.ChangeDepotChange;
import com.dispatchflow.fleet.application.service.register.ChangeDepotHours;
import com.dispatchflow.fleet.application.service.register.ChangeDepotHoursChange;
import com.dispatchflow.fleet.application.service.register.ChangeVehicle;
import com.dispatchflow.fleet.application.service.register.ChangeVehicleChange;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Fleet's use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a service with no built body is never wired (ADR-119 decision 4, ADR-203), but as below.
 * {@code @Import} lets Spring call each constructor, so none is written twice: no {@code @Bean}
 * method and no scan. It stays package-private and lists only this module's {@code
 * application.service} classes ({@code ApplicationRules} rule 15).
 *
 * <p>{@code FleetFactsService} is wired before its bodies are built, because Planning's daily solve
 * takes it (ADR-187 decision 9): each unbuilt body still throws, and #210 builds them without
 * touching this list.
 *
 * <p>The depot slice (#195) wires {@code FleetQueries} and the depot use cases with their {@code
 * Change}s, and #200 the use cases that add and change a vehicle. {@code FleetQueries} is wired for
 * its built {@code register}, while {@code drivers} still throws until #201, as ADR-203 allows. The
 * driver and roster use cases join this list as #201 and #210 build them.
 */
@Configuration(proxyBeanMethods = false)
@Import({
    FleetFactsService.class,
    FleetQueries.class,
    AddDepot.class,
    AddDepotChange.class,
    ChangeDepot.class,
    ChangeDepotChange.class,
    ChangeDepotHours.class,
    ChangeDepotHoursChange.class,
    AddVehicle.class,
    AddVehicleChange.class,
    ChangeVehicle.class,
    ChangeVehicleChange.class
})
class FleetConfiguration {}
