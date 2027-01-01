package com.dispatchflow.fleet.application.port.out;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.fleet.domain.roster.DayRoster;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The day rosters, in memory, for application tests. It does to a roster what the JPA adapter's
 * writes do: {@link #add} refuses a date that already has a roster with {@code StaleVersion}, as a
 * losing first save does against the table's unique date, and {@link #save} refuses a roster whose
 * version moved since it was loaded. Both move the roster's version, by {@link
 * com.dispatchflow.shared.AsSaved#saveInMemory} (ADR-126, ADR-127).
 */
public final class InMemoryDayRosterRepository implements DayRosterRepository {

    private static final String KIND = DayRoster.class.getSimpleName();

    private final Map<DeliveryDate, DayRoster> rosters = new LinkedHashMap<>();
    private final Map<DeliveryDate, Version> storedVersions = new LinkedHashMap<>();

    /**
     * Keeps a roster a test built and saved, at the version it was saved at.
     *
     * @param saved the roster, saved at least once
     * @return this repository
     * @throws IllegalArgumentException when the roster was never saved
     */
    public InMemoryDayRosterRepository addSaved(DayRoster saved) {
        if (saved.savedVersion().isEmpty()) {
            throw new IllegalArgumentException("a roster added as saved must have been saved");
        }
        keep(saved);
        return this;
    }

    /**
     * The version a date's roster was last stored at. {@link #find} hands out the live instance, so
     * a test reads this to tell a {@code Change} that stored from one that only changed the loaded
     * roster.
     *
     * @param date the roster's date
     * @return the stored version, or empty when the date has no stored roster
     */
    public Optional<Version> storedVersion(DeliveryDate date) {
        return Optional.ofNullable(storedVersions.get(date));
    }

    @Override
    public Optional<DayRoster> find(DeliveryDate date) {
        return Optional.ofNullable(rosters.get(date));
    }

    @Override
    public void add(DayRoster roster) {
        if (roster.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a roster never saved");
        }
        if (rosters.containsKey(roster.date())) {
            throw new StaleVersion(KIND, roster.id().value());
        }
        keep(saveInMemory(roster));
    }

    @Override
    public void save(DayRoster roster) {
        if (!roster.version().equals(storedVersions.get(roster.date()))) {
            throw new StaleVersion(KIND, roster.id().value());
        }
        keep(saveInMemory(roster));
    }

    private void keep(DayRoster roster) {
        rosters.put(roster.date(), roster);
        storedVersions.put(roster.date(), roster.version());
    }
}
