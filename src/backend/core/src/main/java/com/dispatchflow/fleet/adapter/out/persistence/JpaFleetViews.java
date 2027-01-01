package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.StoredRosterEntry;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Fleet's read models over its own tables (ADR-178): {@link #getFleetRegister} reads the register's
 * depots, vehicles and version through {@link FleetRegisterRows}, each value selected by its path
 * and rebuilt through its own mapping (decision 4), so no aggregate is loaded and no column is
 * mapped by hand. {@link #listDrivers} reads the driver records the same way, through {@link
 * DriverRows}, and {@link #getRoster} a date's roster through {@link RosterRows}, with the status
 * of each rostered driver's record.
 *
 * <p>A stored value that its type refuses, or a driver row whose status, times and contact don't
 * fit each other, makes the read fail with {@code StoredStateInvalid}, or with Hibernate's wrapper
 * of it.
 */
@Component
class JpaFleetViews implements FleetViews {

    private final FleetRegisterRows registerRows;
    private final DriverRows driverRows;
    private final Drivers drivers;
    private final RosterRows rosterRows;

    JpaFleetViews(FleetRegisterRows registerRows, DriverRows driverRows, Drivers drivers, RosterRows rosterRows) {
        this.registerRows = registerRows;
        this.driverRows = driverRows;
        this.drivers = drivers;
        this.rosterRows = rosterRows;
    }

    @Override
    public RegisterView getFleetRegister() {
        Optional<Version> version = registerRows.findVersion(FleetRegister.KEY).map(Version::of);
        List<DepotRow> depots = registerRows.listDepots(FleetRegister.KEY).stream()
                .map(StoredDepotRow::toRow)
                .toList();
        List<VehicleRow> vehicles = registerRows.listVehicles(FleetRegister.KEY).stream()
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
    public List<DriverView> listDrivers() {
        List<UUID> order = drivers.listIdsInRegistrationOrder();
        Map<UUID, StoredDriverRow> byAccount =
                driverRows.listAll().stream().collect(Collectors.toMap(StoredDriverRow::id, Function.identity()));
        Map<UUID, Map<DayOfWeek, ShiftHours>> weeklyShifts = driverRows.listWeeklyShifts().stream()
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
     * {@inheritDoc}
     *
     * <p>It costs four queries however many drivers are rostered, and three when none is: the
     * version, the entries, the unavailable vehicles, and the rostered drivers' records. A rostered
     * driver with no record, which no change makes, reads as {@code NOT_A_DRIVER}.
     */
    @Override
    public RosterView getRoster(DeliveryDate date) {
        Optional<Version> version = rosterRows.findVersion(date).map(Version::of);
        List<RosterEntry> entries = rosterRows.listEntries(date).stream()
                .map(StoredRosterEntry::toRosterEntry)
                .toList();
        List<VehicleId> unavailable = rosterRows.listUnavailableVehicles(date.value()).stream()
                .map(VehicleId::of)
                .toList();
        Map<UUID, DriverStatus> statuses = entries.isEmpty()
                ? Map.of()
                : driverRows
                        .listStatuses(entries.stream()
                                .map(entry -> entry.driver().value())
                                .toList())
                        .stream()
                        .collect(Collectors.toMap(
                                DriverRows.StatusRow::getId,
                                row -> DriverStatus.ofStored(
                                        row.getStatus(), row.getRetiredAt(), row.getAnonymizedAt())));
        List<RosterView.Line> lines = entries.stream()
                .map(entry -> new RosterView.Line(
                        entry, recordStatusOf(statuses.get(entry.driver().value()))))
                .toList();
        return new RosterView(date, lines, unavailable, version);
    }

    /**
     * The status a driver record gives on its own. {@code RosterQueries} then asks Access about an
     * active one.
     */
    private static DriverStatusFact recordStatusOf(@Nullable DriverStatus record) {
        return switch (record) {
            case null -> DriverStatusFact.NOT_A_DRIVER;
            case DriverStatus.Active active -> DriverStatusFact.ACTIVE;
            case DriverStatus.Retired retired -> DriverStatusFact.RETIRED;
            case DriverStatus.Anonymized anonymized -> DriverStatusFact.ANONYMIZED;
        };
    }
}
