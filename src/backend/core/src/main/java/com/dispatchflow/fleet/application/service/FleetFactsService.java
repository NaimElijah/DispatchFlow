package com.dispatchflow.fleet.application.service;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.fleet.application.api.AssignabilityFact;
import com.dispatchflow.fleet.application.api.DepotFact;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.api.FleetChanges;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.fleet.application.api.RegisterFacts;
import com.dispatchflow.fleet.application.api.RosterFacts;
import com.dispatchflow.fleet.application.api.RosteredDriver;
import com.dispatchflow.fleet.application.api.VehicleFact;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.register.Depot;
import com.dispatchflow.fleet.domain.register.Vehicle;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlainText;
import com.dispatchflow.shared.TextKind;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fleet's implementation of {@code FleetFacts}: the register and the rosters as Planning and Live
 * Operations read them, translated from Fleet's own values (DL §2.2, §2.3 rule 1, ADR-056).
 *
 * <p>Whether each driver is active combines Access's {@link Accounts} answer, asked at each read,
 * with the driver record's {@code DriverStatus}, read through {@code Driver.status} (ADR-062,
 * ADR-103): {@link #getRosterOn} asks {@code activeDriversAmong} at most once, for the date's
 * drivers whose record is active, and keeps the active ones (DL §4.2); {@link #findRosteredDriver}
 * asks {@code activeDriversAmong} for its one driver, when their record is active.
 *
 * <p>{@link #checkAssignable} and {@link #changesSince} serve hand-overs and re-optimization, and
 * their bodies are not built yet. Once built, {@code checkAssignable} asks {@code isActiveDriver},
 * gives the combined answer, as the domain's {@code ActiveState}, to {@code
 * DayRoster.checkAssignable}, and turns its refusal into an {@link AssignabilityFact.Reason}.
 * {@code changesSince} also needs a
 * record of when each entry last changed, which neither {@code FleetRegister} nor {@code DayRoster}
 * keeps.
 *
 * <p>Its reads join the caller's transaction and run at that transaction's isolation level, such as
 * the daily solve's read-only one at REPEATABLE READ. The class names no level of its own, so a
 * call made outside a transaction opens one at READ COMMITTED, the level every connection is pinned
 * to (ADR-162 decision 6, ADR-179).
 */
@Transactional(readOnly = true)
public class FleetFactsService implements FleetFacts {

    private final FleetRegisterRepository registers;
    private final DayRosterRepository rosters;
    private final DriverRepository drivers;
    private final Accounts accounts;

    /**
     * Creates the service.
     *
     * @param registers where the fleet register is kept
     * @param rosters where the day rosters are kept
     * @param drivers where the driver records are kept, for each record's state
     * @param accounts Access's answer on whether an account is active and holds the Driver role
     */
    public FleetFactsService(
            FleetRegisterRepository registers,
            DayRosterRepository rosters,
            DriverRepository drivers,
            Accounts accounts) {
        this.registers = registers;
        this.rosters = rosters;
        this.drivers = drivers;
        this.accounts = accounts;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Every depot and vehicle, retired ones included, each vehicle marked with whether it is
     * active; before the register is first stored it has neither.
     */
    @Override
    public RegisterFacts getFleetRegister() {
        return registers
                .find()
                .map(register -> new RegisterFacts(
                        register.depots().stream()
                                .map(FleetFactsService::toDepotFact)
                                .toList(),
                        register.vehicles().stream()
                                .map(FleetFactsService::toVehicleFact)
                                .toList()))
                .orElseGet(() -> new RegisterFacts(List.of(), List.of()));
    }

    /**
     * {@inheritDoc}
     *
     * <p>It reads each rostered driver's record, and asks Access at most once which of the drivers
     * whose record is active are active drivers.
     */
    @Override
    public RosterFacts getRosterOn(DeliveryDate date) {
        Optional<DayRoster> found = rosters.find(date);
        if (found.isEmpty()) {
            return new RosterFacts(date, List.of(), List.of());
        }
        DayRoster roster = found.get();
        List<RosterEntry> entries = roster.entries();
        Map<AccountId, DriverStatusFact> statuses =
                statusesOf(entries.stream().map(RosterEntry::driver).toList());
        List<RosteredDriver> active = entries.stream()
                .filter(entry -> statuses.get(entry.driver()) == DriverStatusFact.ACTIVE)
                .map(entry -> toRosteredDriver(entry, DriverStatusFact.ACTIVE))
                .toList();
        return new RosterFacts(date, active, roster.unavailableVehicles());
    }

    /**
     * {@inheritDoc}
     *
     * <p>Access is asked only when the driver's record is active: a retired or anonymized record
     * gives its own status, and a driver with no record is no driver.
     *
     * @throws NotFound when the driver is on the roster, their record is active and no account has
     *     their ID
     */
    @Override
    public Optional<RosteredDriver> findRosteredDriver(DeliveryDate date, AccountId driver) {
        return rosters.find(date)
                .flatMap(roster -> roster.entryOf(driver))
                .map(entry ->
                        toRosteredDriver(entry, statusesOf(List.of(driver)).get(driver)));
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public AssignabilityFact checkAssignable(DeliveryDate date, VehicleId vehicle, AccountId driver) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public FleetChanges changesSince(DeliveryDate date, Instant since) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Each driver's status, the first that holds of {@code ANONYMIZED}, {@code RETIRED} and {@code
     * NOT_A_DRIVER}, else {@code ACTIVE} (ADR-062): a record's own state first, then Access's answer,
     * asked in one call about all the drivers whose record is active.
     */
    private Map<AccountId, DriverStatusFact> statusesOf(List<AccountId> asked) {
        Map<AccountId, Driver> records =
                drivers.listByIds(asked).stream().collect(Collectors.toMap(Driver::id, Function.identity()));
        Map<AccountId, DriverStatusFact> statuses = new LinkedHashMap<>();
        for (AccountId driver : asked) {
            statuses.put(driver, recordStatusOf(Optional.ofNullable(records.get(driver))));
        }
        List<AccountId> activeRecords = statuses.entrySet().stream()
                .filter(status -> status.getValue() == DriverStatusFact.ACTIVE)
                .map(Map.Entry::getKey)
                .toList();
        if (!activeRecords.isEmpty()) {
            Set<AccountId> activeDrivers = accounts.activeDriversAmong(activeRecords);
            activeRecords.stream()
                    .filter(driver -> !activeDrivers.contains(driver))
                    .forEach(driver -> statuses.put(driver, DriverStatusFact.NOT_A_DRIVER));
        }
        return statuses;
    }

    /**
     * The status a driver record gives alone: {@code ACTIVE} for an active one, until Access
     * answers, and {@code NOT_A_DRIVER} when there is no record.
     */
    private static DriverStatusFact recordStatusOf(Optional<Driver> record) {
        return record.map(driver -> switch (driver.status()) {
                    case DriverStatus.Active active -> DriverStatusFact.ACTIVE;
                    case DriverStatus.Retired retired -> DriverStatusFact.RETIRED;
                    case DriverStatus.Anonymized anonymized -> DriverStatusFact.ANONYMIZED;
                })
                .orElse(DriverStatusFact.NOT_A_DRIVER);
    }

    private static RosteredDriver toRosteredDriver(RosterEntry entry, DriverStatusFact status) {
        return new RosteredDriver(
                entry.driver(),
                new TimeWindow(entry.shift().start(), entry.shift().end()),
                entry.vehicle().drivenVehicle(),
                entry.availability() == Availability.AVAILABLE,
                status);
    }

    private static DepotFact toDepotFact(Depot depot) {
        return new DepotFact(
                depot.id(),
                depot.location(),
                depot.hours().map(hours -> new DepotFact.OpeningHours(hours.opens(), hours.closes())));
    }

    private static VehicleFact toVehicleFact(Vehicle vehicle) {
        VehicleDetails details = vehicle.details();
        return new VehicleFact(
                vehicle.id(),
                // The stored name already passed this rule, as a VehicleName, so it is never refused here.
                PlainText.of(TextKind.NAME, details.name().value()),
                details.capacity().weight(),
                details.capacity().volume(),
                details.startDepot(),
                details.endDepot(),
                vehicle.retiredAt().isEmpty());
    }
}
