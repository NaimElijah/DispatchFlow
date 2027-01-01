package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link AssignVehicle}: it asks Access whether the account is an active driver
 * and reads the driver record (ADR-062), reads whether the register's vehicle is active, loads the
 * date's roster or opens one, checks the version the caller saw, assigns the vehicle, stores the
 * roster and writes the audit record of its success, all in one transaction (DL §3.6, TS §6.2,
 * ADR-129, ADR-149). Before the register is first stored no vehicle is active.
 */
@Transactional
public class AssignVehicleChange {

    private final DayRosterRepository rosters;
    private final DriverRepository drivers;
    private final FleetRegisterRepository registers;
    private final Accounts accounts;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param rosters where the day rosters are kept
     * @param drivers where the driver records are kept
     * @param registers where the fleet register is kept, for whether the vehicle is active
     * @param accounts Access's answer on whether an account is an active driver (ADR-062)
     * @param ids where a new roster's ID comes from (ADR-127 decision 5)
     * @param clock the clock. The time is read before today's date, which the past-date rule
     *     compares with, so that no success is recorded at a time after the roster's date (BR-142)
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public AssignVehicleChange(
            DayRosterRepository rosters,
            DriverRepository drivers,
            FleetRegisterRepository registers,
            Accounts accounts,
            IdGenerator ids,
            Clock clock,
            AuditLog auditLog) {
        this.rosters = rosters;
        this.drivers = drivers;
        this.registers = registers;
        this.accounts = accounts;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Assigns the vehicle.
     *
     * @param actor the dispatcher
     * @param date the roster's date
     * @param driver the driver's account
     * @param vehicle the vehicle
     * @param expected the version of the date's roster the caller last read, or empty for a date
     *     with none yet (BR-76)
     * @return the roster's version once stored
     * @throws NotFound when no account has the driver's ID
     * @throws RuleViolation with Fleet's {@code DateInPast} (BR-142), {@code NotAnActiveDriver},
     *     {@code VehicleNotActive}, {@code DriverNotRostered}, {@code VehicleAlreadyAssigned} or
     *     {@code DriverAlreadyHasVehicle}
     * @throws StaleVersion when the roster is no longer at {@code expected}, or changed before the
     *     save
     */
    public Version apply(
            Actor actor, DeliveryDate date, AccountId driver, VehicleId vehicle, Optional<Version> expected) {
        Instant now = clock.now();
        LocalDate today = clock.today();
        ActiveState driverState = DriverActivity.activeStateOf(drivers.find(driver), accounts.isActiveDriver(driver));
        ActiveState vehicleState = registers
                .find()
                .map(register -> register.activeStateOf(vehicle))
                .orElse(ActiveState.NOT_ACTIVE);
        DayRoster roster = RosterStore.loadOrOpen(rosters, ids, date);
        RosterStore.requireCurrent(roster, expected);
        roster.assignVehicle(driver, vehicle, driverState, vehicleState, today);
        Version version = RosterStore.addOrSave(rosters, roster);
        auditLog.recordSuccess(
                actor.callContext(),
                now,
                List.of(AuditedRecord.of(roster.id()), AuditedRecord.of(driver), AuditedRecord.of(vehicle)));
        return version;
    }
}
