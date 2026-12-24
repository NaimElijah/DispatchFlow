package com.dispatchflow.fleet;

import com.dispatchflow.fleet.application.service.FleetFactsService;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.driver.ChangeDriverDetails;
import com.dispatchflow.fleet.application.service.driver.ChangeDriverDetailsChange;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.driver.RegisterDriverChange;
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
import com.dispatchflow.fleet.application.service.roster.AssignVehicle;
import com.dispatchflow.fleet.application.service.roster.AssignVehicleChange;
import com.dispatchflow.fleet.application.service.roster.ChangeShift;
import com.dispatchflow.fleet.application.service.roster.ChangeShiftChange;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.fleet.application.service.roster.FillDayRosterChange;
import com.dispatchflow.fleet.application.service.roster.RosterQueries;
import com.dispatchflow.fleet.application.service.roster.UnassignVehicle;
import com.dispatchflow.fleet.application.service.roster.UnassignVehicleChange;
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
 * <p>{@code FleetFactsService} was wired before its bodies were built, because Planning's daily solve
 * takes it (ADR-187 decision 9); its hand-over and re-optimization reads still throw.
 *
 * <p>The depot slice (#195) wires {@code FleetQueries} and the depot use cases with their {@code
 * Change}s, #200 the use cases that add and change a vehicle, #201 those that register a driver and
 * change their details, and #210 the roster's query, fill, shift and vehicle use cases. The other
 * use cases of the register, the drivers and the roster join this list as their bodies are built.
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
    ChangeVehicleChange.class,
    RegisterDriver.class,
    RegisterDriverChange.class,
    ChangeDriverDetails.class,
    ChangeDriverDetailsChange.class,
    RosterQueries.class,
    FillDayRoster.class,
    FillDayRosterChange.class,
    ChangeShift.class,
    ChangeShiftChange.class,
    AssignVehicle.class,
    AssignVehicleChange.class,
    UnassignVehicle.class,
    UnassignVehicleChange.class
})
class FleetConfiguration {}
