package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.fleet.application.port.out.DayRosterRepository;
import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.shared.DayRosterId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * The steps the roster changes share, each run inside the calling {@code Change}'s transaction:
 * load the date's roster, or open one when nobody rostered the date; check the version the caller
 * read (a fill takes none); and store it, with {@code add} the first time and {@code save} after
 * (DL §3.6, ADR-127 decision 5). A roster opened here and refused before its store is never saved,
 * so a refused first change leaves no roster behind.
 */
final class RosterStore {

    private static final String KIND = DayRoster.class.getSimpleName();

    private RosterStore() {}

    /**
     * The date's roster, or a new empty one, never saved, when nobody rostered the date.
     *
     * @param rosters where the day rosters are kept
     * @param ids where a new roster's ID comes from
     * @param date the date
     * @return the roster
     */
    static DayRoster loadOrOpen(DayRosterRepository rosters, IdGenerator ids, DeliveryDate date) {
        return rosters.find(date).orElseGet(() -> DayRoster.open(DayRosterId.of(ids.next()), date));
    }

    /**
     * Refuses a change made against a version that is no longer the roster's (BR-76).
     *
     * @param roster the roster just loaded or opened
     * @param expected the version the caller read, or empty when it sent {@code If-None-Match: *}
     * @throws StaleVersion when the roster is stored and the caller read another version or none, or
     *     it is not stored and the caller read one
     */
    static void requireCurrent(DayRoster roster, Optional<Version> expected) {
        StaleVersion.requireCurrent(KIND, roster.id().value(), roster.savedVersion(), expected);
    }

    /**
     * Stores the changed roster: adds one never saved, and saves one loaded. A save moves the
     * version even when the change left the roster as it was.
     *
     * @param rosters where the day rosters are kept
     * @param roster the changed roster
     * @return its version once stored
     * @throws StaleVersion when another call stored the date's roster first, or changed it since it
     *     was loaded
     */
    static Version addOrSave(DayRosterRepository rosters, DayRoster roster) {
        if (roster.savedVersion().isPresent()) {
            rosters.save(roster);
        } else {
            rosters.add(roster);
        }
        return roster.version();
    }
}
