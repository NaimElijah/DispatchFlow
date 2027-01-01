package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link UnassignVehicle}: it loads the date's roster or opens one, checks the
 * version the caller saw, records that the driver drives no vehicle, stores the roster and writes
 * the audit record of its success, all in one transaction (DL §3.6, TS §6.2, ADR-129, ADR-149).
 */
@Transactional
public class UnassignVehicleChange {

    private final DayRosterRepository rosters;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param rosters where the day rosters are kept
     * @param ids where a new roster's ID comes from (ADR-127 decision 5)
     * @param clock the clock. The time is read before today's date, which the past-date rule
     *     compares with, so that no success is recorded at a time after the roster's date (BR-142)
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public UnassignVehicleChange(DayRosterRepository rosters, IdGenerator ids, Clock clock, AuditLog auditLog) {
        this.rosters = rosters;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Takes the vehicle off the driver.
     *
     * @param actor the dispatcher
     * @param date the roster's date
     * @param driver the driver's account
     * @param expected the version of the date's roster the caller last read, or empty for a date
     *     with none yet (BR-76)
     * @return the roster's version once stored
     * @throws RuleViolation with Fleet's {@code DateInPast} for a past date (BR-142), or {@code
     *     DriverNotRostered} when the driver has no shift that date
     * @throws StaleVersion when the roster is no longer at {@code expected}, or changed before the
     *     save
     */
    public Version apply(Actor actor, DeliveryDate date, AccountId driver, Optional<Version> expected) {
        Instant now = clock.now();
        LocalDate today = clock.today();
        DayRoster roster = RosterStore.loadOrOpen(rosters, ids, date);
        RosterStore.requireCurrent(roster, expected);
        roster.unassignVehicle(driver, today);
        Version version = RosterStore.addOrSave(rosters, roster);
        auditLog.recordSuccess(
                actor.callContext(), now, List.of(AuditedRecord.of(roster.id()), AuditedRecord.of(driver)));
        return version;
    }
}
