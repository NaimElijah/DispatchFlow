package com.dispatchflow.fleet.application.service;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.fleet.application.service.driver.ProposedDriver;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.register.ProposedDepotHours;
import com.dispatchflow.fleet.application.service.register.ProposedVehicle;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.fleet.application.service.roster.FilledRoster;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.VehicleId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

/**
 * Stores a day's fleet the way a dispatcher does, through the use cases the API calls, for an
 * integration test that needs a depot, vehicles, drivers and a date's roster in Fleet's tables, such
 * as one that runs a solve. Every call commits, unless the test wraps it in a transaction of its
 * own. The fleet register is one record that the register's tests empty before each test, so a
 * test that uses this empties it first too, and fills its roster on a date no other test uses.
 *
 * @param addDepot the use case that adds a depot
 * @param addVehicle the use case that adds a vehicle
 * @param registerDriver the use case that registers a driver
 * @param fillDayRoster the use case that fills a date's roster from the drivers' defaults
 * @param fleetQueries the register's read, for the version each add sends
 */
public record FleetDesk(
        AddDepot addDepot,
        AddVehicle addVehicle,
        RegisterDriver registerDriver,
        FillDayRoster fillDayRoster,
        FleetQueries fleetQueries) {

    /** When the default shift of a driver registered here starts (FR-189). */
    public static final LocalTime SHIFT_START = LocalTime.of(8, 0);

    /** When that default shift ends. */
    public static final LocalTime SHIFT_END = LocalTime.of(16, 0);

    /**
     * Adds a depot, open from 06:00 to 20:00, at a point.
     *
     * @param at where it is, inside the service area
     * @return the depot
     */
    public DepotId addDepotAt(GeoPoint at) {
        return addDepot.add(
                        dispatcher(),
                        "FleetDesk depot",
                        Optional.of(at),
                        Optional.of(new ProposedDepotHours(LocalTime.of(6, 0), LocalTime.of(20, 0))),
                        fleetQueries.getFleetRegister(dispatcher()).version())
                .depot();
    }

    /**
     * Adds a vehicle of 1,000 kg and 5,000 litres, whose routes start and end at a depot.
     *
     * @param name its name, unique among the active vehicles
     * @param plate its plate, unique among the active vehicles
     * @param depot where its routes start and end
     * @return the vehicle
     */
    public VehicleId addVehicleAt(String name, String plate, DepotId depot) {
        return addVehicle
                .add(
                        dispatcher(),
                        new ProposedVehicle(
                                name, plate, BigDecimal.valueOf(1000), BigDecimal.valueOf(5000), depot, depot),
                        fleetQueries.getFleetRegister(dispatcher()).version())
                .vehicle();
    }

    /**
     * Registers a driver for an account that is an active driver, such as a seeded one ({@code
     * TestActors.of("driver-2")}), with the default shift {@link #SHIFT_START} to {@link #SHIFT_END}
     * and a default vehicle.
     *
     * @param account the driver's account
     * @param vehicle the vehicle a date gets by default
     */
    public void registerDriverWithVehicle(AccountId account, VehicleId vehicle) {
        registerDriver.register(
                dispatcher(),
                account,
                new ProposedDriver("FleetDesk driver", "050-0012347", SHIFT_START, SHIFT_END, vehicle));
    }

    /**
     * Fills a date's roster from the drivers' defaults.
     *
     * @param date the date, on no other test's day
     * @return the drivers filled and skipped
     */
    public FilledRoster fillRoster(LocalDate date) {
        return fillDayRoster.fill(dispatcher(), date);
    }

    private static Actor dispatcher() {
        return TestActors.dispatcher();
    }
}
