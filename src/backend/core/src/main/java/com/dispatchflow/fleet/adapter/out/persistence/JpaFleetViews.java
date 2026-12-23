package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Fleet's read models over its own tables (ADR-178): {@link #register} reads the register's depots,
 * vehicles and version through {@link FleetRegisterRows}, each value selected by its path and
 * rebuilt through its own mapping (decision 4), so no aggregate is loaded and no column is mapped by
 * hand. {@link #drivers} reads the driver records the same way, through {@link DriverRows}.
 *
 * <p>{@link #roster} waits for #210, so it throws.
 */
@Component
class JpaFleetViews implements FleetViews {

    private final FleetRegisterRows registerRows;
    private final DriverRows driverRows;
    private final Drivers drivers;

    JpaFleetViews(FleetRegisterRows registerRows, DriverRows driverRows, Drivers drivers) {
        this.registerRows = registerRows;
        this.driverRows = driverRows;
        this.drivers = drivers;
    }

    @Override
    public RegisterView register() {
        Optional<Version> version = registerRows.version(FleetRegister.KEY).map(Version::of);
        List<DepotRow> depots = registerRows.depots(FleetRegister.KEY).stream()
                .map(StoredDepotRow::toRow)
                .toList();
        List<VehicleRow> vehicles = registerRows.vehicles(FleetRegister.KEY).stream()
                .map(StoredVehicleRow::toRow)
                .toList();
        return new RegisterView(depots, vehicles, version);
    }

    /**
     * {@inheritDoc}
     *
     * <p>It costs three queries whatever the number of drivers: their order, their columns and their
     * weekly shifts. The order is read first, and a driver's row is never deleted, so every driver in
     * it is among the rows read after it.
     */
    @Override
    public List<DriverView> drivers() {
        List<UUID> order = drivers.inRegistrationOrder();
        Map<UUID, StoredDriverRow> byAccount =
                driverRows.all().stream().collect(Collectors.toMap(StoredDriverRow::id, Function.identity()));
        Map<UUID, Map<DayOfWeek, ShiftHours>> weeklyShifts = driverRows.weeklyShifts().stream()
                .collect(Collectors.groupingBy(
                        StoredWeeklyShiftRow::driver,
                        Collectors.toMap(StoredWeeklyShiftRow::day, StoredWeeklyShiftRow::hours)));
        return order.stream()
                .map(account -> Objects.requireNonNull(
                                byAccount.get(account), "a driver listed in registration order must have a row")
                        .toView(WeeklyShifts.of(weeklyShifts.getOrDefault(account, Map.of()))))
                .toList();
    }

    /**
     * One date's roster.
     *
     * <p>To Be Implemented.
     *
     * @param date the date
     * @return never
     * @throws UnsupportedOperationException always, until #210 builds the roster slice
     */
    @Override
    public RosterView roster(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
