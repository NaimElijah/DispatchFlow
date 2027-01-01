package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Accounts;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.RosterDefault;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.fleet.domain.roster.RosterFill;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link FillDayRoster}: it reads every driver record and asks Access once which
 * of the active ones are active drivers (ADR-062), takes each one's default for the date, reads the
 * register's active vehicles, loads the date's roster or opens one, fills it, stores it when the
 * fill gave anyone a value, and writes the audit record of its success, all in one transaction (DL
 * §3.6, TS §6.2, ADR-129, ADR-149).
 *
 * <p>Only the accounts of active records are asked about: a retired or anonymized record gives no
 * default whatever Access answers. A fill that gave nobody a value stores nothing, so it neither
 * moves the version nor stores an empty roster. Its success record names the date's roster, when
 * one is stored, and then the drivers it filled (ADR-220).
 */
@Transactional
public class FillDayRosterChange {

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
     * @param drivers where the driver records are kept, with their defaults
     * @param registers where the fleet register is kept, for its active vehicles
     * @param accounts Access's answer on which accounts are active drivers (ADR-062)
     * @param ids where a new roster's ID comes from (ADR-127 decision 5)
     * @param clock the clock. The time is read before today's date, which the past-date rule
     *     compares with, so that no success is recorded at a time after the roster's date (BR-142)
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public FillDayRosterChange(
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
     * Fills the roster.
     *
     * @param actor the dispatcher
     * @param date the date to fill
     * @return the drivers filled and skipped, and the roster's version after the fill, which is
     *     empty when the date still has no stored roster
     * @throws NotFound when the account of an active driver record no longer exists
     * @throws RuleViolation with Fleet's {@code DateInPast} for a past date (BR-142)
     * @throws StaleVersion when another call stored or changed the date's roster first
     */
    public FilledRoster apply(Actor actor, DeliveryDate date) {
        Instant now = clock.now();
        LocalDate today = clock.today();
        List<Driver> registered = drivers.listAll();
        List<AccountId> activeRecords = registered.stream()
                .filter(driver -> DriverActivity.hasActiveRecord(Optional.of(driver)))
                .map(Driver::id)
                .toList();
        Set<AccountId> activeAccounts = activeRecords.isEmpty() ? Set.of() : accounts.activeDriversAmong(activeRecords);
        List<RosterDefault> defaults = registered.stream()
                .flatMap(driver -> driver
                        .rosterDefaultOn(
                                date,
                                activeAccounts.contains(driver.id()) ? ActiveState.ACTIVE : ActiveState.NOT_ACTIVE)
                        .stream())
                .toList();
        List<VehicleId> activeVehicles =
                registers.find().map(FleetRegister::activeVehicleIds).orElse(List.of());
        DayRoster roster = RosterStore.loadOrOpen(rosters, ids, date);
        RosterFill fill = roster.fill(defaults, activeVehicles, today);
        if (!fill.filledDrivers().isEmpty()) {
            RosterStore.addOrSave(rosters, roster);
        }
        auditLog.recordSuccess(actor.callContext(), now, buildAuditedRecords(roster, fill));
        return new FilledRoster(fill, roster.savedVersion());
    }

    /** The date's roster, when one is stored, and then the drivers filled. */
    private static List<AuditedRecord> buildAuditedRecords(DayRoster roster, RosterFill fill) {
        List<AuditedRecord> named = new ArrayList<>();
        if (roster.savedVersion().isPresent()) {
            named.add(AuditedRecord.of(roster.id()));
        }
        fill.filledDrivers().forEach(driver -> named.add(AuditedRecord.of(driver)));
        return List.copyOf(named);
    }
}
