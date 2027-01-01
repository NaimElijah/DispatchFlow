package com.dispatchflow.fleet.domain.roster;

import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.FleetError.DateInPast;
import com.dispatchflow.fleet.domain.FleetError.DriverAlreadyHasVehicle;
import com.dispatchflow.fleet.domain.FleetError.DriverMarkedUnavailable;
import com.dispatchflow.fleet.domain.FleetError.DriverNotRostered;
import com.dispatchflow.fleet.domain.FleetError.NotAnActiveDriver;
import com.dispatchflow.fleet.domain.FleetError.VehicleAlreadyAssigned;
import com.dispatchflow.fleet.domain.FleetError.VehicleNotActive;
import com.dispatchflow.fleet.domain.RosterDefault;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.AggregateRoot;
import com.dispatchflow.shared.DayRosterId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.StoredLists;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * One delivery date's roster (DL §4.2, §17): who works, their shift, the vehicle each drives, and
 * which drivers and vehicles are marked unavailable (FR-54, FR-07, FR-82). On its date a driver
 * drives at most one vehicle and a vehicle has at most one driver, and every shift lies on the
 * date (FR-190).
 *
 * <p>Dispatchers change it until its date is over: each of their commands takes today and refuses a
 * past date (BR-142). Once hand-overs are built, Planning's hand-over listener changes it too,
 * through {@link #moveVehicleWithRoute} (FR-191), on any date. Every method checks all its rules
 * before it changes anything, every change ends by checking the invariants at rest, and no method
 * raises an event.
 *
 * <p>It is mapped for JPA (ADR-126): it is found by its date, which its table keeps unique, and
 * keyed by a UUID beside it (ADR-127 decision 5). Its entries have no ID, so they are values,
 * stored in the order the drivers were rostered and searched by driver (ADR-127 decisions 3 and
 * 4); its unavailable vehicles are a list, in the order they were marked.
 */
@Entity
@Table(schema = "fleet", name = "day_roster")
public class DayRoster extends AggregateRoot {

    @Id
    private UUID id;

    private DeliveryDate date;

    // Insertion order, so the getters list drivers and vehicles the same way every time.
    @ElementCollection
    @CollectionTable(schema = "fleet", name = "roster_entry", joinColumns = @JoinColumn(name = "day_roster_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredRosterEntry> entries = new ArrayList<>();

    @ElementCollection
    @CollectionTable(schema = "fleet", name = "unavailable_vehicle", joinColumns = @JoinColumn(name = "day_roster_id"))
    @OrderColumn(name = "position", nullable = false)
    @Column(name = "vehicle")
    private List<VehicleId> unavailableVehicles = new ArrayList<>();

    /** For Hibernate, which sets the fields from the stored rows and then runs {@link #checkStored}. */
    protected DayRoster() {}

    private DayRoster(DayRosterId id, DeliveryDate date) {
        this.id = id.value();
        this.date = date;
    }

    /**
     * Opens an empty roster for a date. {@link #fill} can then give it the drivers' defaults, or
     * {@link #changeShift} add one driver.
     *
     * @param id the new roster's ID, from {@code IdGenerator}; the date stays the roster's
     *     identity, and its table refuses a second roster for one date
     * @param date the delivery date
     * @return the new roster, never saved
     */
    public static DayRoster open(DayRosterId id, DeliveryDate date) {
        return new DayRoster(Objects.requireNonNull(id, "id"), Objects.requireNonNull(date, "date"));
    }

    /**
     * Checks the roster as Hibernate loaded it against the invariants that hold at rest (ADR-126
     * decision 8): each driver and each unavailable vehicle appears once, no vehicle has two
     * drivers, and every shift lies on the roster's date (FR-190).
     *
     * @throws StoredStateInvalid when a stored list has a gap in its positions, the stored state
     *     breaks one of them, or a stored shift falls in an hour the clock skips on its date
     */
    @PostLoad
    void checkStored() {
        brokenRule().ifPresent(broken -> {
            throw new StoredStateInvalid(DayRoster.class, broken);
        });
    }

    /** The first invariant at rest the roster breaks, if any: those {@link #checkStored} names. */
    private Optional<String> brokenRule() {
        if (StoredLists.anyHasGap(entries, unavailableVehicles)) {
            return Optional.of(StoredLists.GAP);
        }
        Set<AccountId> drivers = new HashSet<>();
        Set<VehicleId> driven = new HashSet<>();
        for (RosterEntry entry : entries()) {
            if (!drivers.add(entry.driver())) {
                return Optional.of("a driver appears twice");
            }
            if (entry.drivenVehicle().filter(vehicle -> !driven.add(vehicle)).isPresent()) {
                return Optional.of("a vehicle has two drivers");
            }
            if (!entry.shift().date().equals(date)) {
                return Optional.of("a shift lies on another date");
            }
        }
        if (Set.copyOf(unavailableVehicles).size() < unavailableVehicles.size()) {
            return Optional.of("a vehicle is marked unavailable twice");
        }
        return Optional.empty();
    }

    /**
     * Checks the state a command left against every invariant at rest (ADR-126 decision 11). Every
     * rule a caller can break was checked before the command changed anything, so a broken
     * invariant here is a bug in the command, not a refusal, and the error rolls its transaction
     * back.
     */
    private void requireInvariants() {
        brokenRule().ifPresent(broken -> {
            throw new AssertionError("a day roster command left a state that breaks: " + broken);
        });
    }

    /**
     * The roster's ID. An audit record names the roster by it, also the record of a change refused
     * because the roster had changed since the caller read it (ADR-220). The date, not this ID, is
     * the roster's identity.
     *
     * @return the ID it was opened with
     */
    public DayRosterId id() {
        return DayRosterId.of(id);
    }

    /**
     * The date the roster is for, which finds it; its table keeps one roster per date.
     *
     * @return the delivery date
     */
    public DeliveryDate date() {
        return date;
    }

    /**
     * Every driver on the roster (FR-54).
     *
     * @return one entry per rostered driver, unmodifiable, in the order they were rostered
     */
    public List<RosterEntry> entries() {
        return entries.stream().map(StoredRosterEntry::toRosterEntry).toList();
    }

    /**
     * The vehicles marked unavailable on the date (FR-07, FR-301).
     *
     * @return an unmodifiable copy, in the order they were marked
     */
    public List<VehicleId> unavailableVehicles() {
        return List.copyOf(unavailableVehicles);
    }

    /**
     * Fills the values of this date that nobody has set from each driver's default (FR-79, FR-189,
     * ADR-103). A driver not yet on the roster gets their default shift and vehicle. A driver
     * already on it keeps their shift and availability, and gets their default vehicle only if
     * their vehicle is not set, on a day off too; a vehicle or "no vehicle" a dispatcher chose
     * stays. A default with no hours, for a weekday the driver's weekly shifts leave off, never
     * adds an entry, and a driver without an entry is then not reported. Filling again with the
     * same arguments changes nothing, and a later default for a driver already in the list is
     * ignored.
     *
     * <p>A driver whose default can't be used is skipped and reported, and every other driver is
     * still filled: the driver is not active, the default vehicle is retired or unknown or another
     * driver has it, or the shift falls in the hour the clock skips on this date. A skipped
     * driver's entry stays as it was. A driver whose vehicle is already set, or set to none, needs
     * nothing from the default, so they are not reported, even when they are not active.
     *
     * @param defaults each active driver record's default, from {@link
     *     com.dispatchflow.fleet.domain.driver.Driver#rosterDefaultOn},
     *     with Access's answer on the account
     * @param activeVehicles the fleet register's active vehicles, from {@link
     *     com.dispatchflow.fleet.domain.register.FleetRegister#activeVehicleIds()}
     * @param today the current date in {@code Asia/Jerusalem}
     * @return the drivers filled and the drivers skipped, each with its reason
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142)
     */
    public RosterFill fill(List<RosterDefault> defaults, List<VehicleId> activeVehicles, LocalDate today) {
        requireNotPast(today);
        Set<VehicleId> active = Set.copyOf(activeVehicles);
        Set<AccountId> seen = new LinkedHashSet<>();
        List<AccountId> filled = new ArrayList<>();
        List<SkippedDriver> skipped = new ArrayList<>();
        for (RosterDefault fallback : defaults) {
            AccountId driver = fallback.driver();
            RosterEntry current = findEntry(driver).orElse(null);
            boolean nothingToFill = current != null && !(current.vehicle() instanceof RosterVehicle.NotSet);
            // On a day off a fill doesn't add a driver not on the roster, so nothing is reported.
            boolean dayOffAndNotRostered = current == null && fallback.hours().isEmpty();
            if (!seen.add(driver) || nothingToFill || dayOffAndNotRostered) {
                continue;
            }
            Optional<DomainError> refusal = findReasonToSkip(fallback, current, active);
            if (refusal.isPresent()) {
                skipped.add(new SkippedDriver(driver, refusal.get()));
                continue;
            }
            RosterVehicle vehicle = new RosterVehicle.Assigned(fallback.vehicle());
            addOrReplaceEntry(
                    current == null
                            ? new RosterEntry(
                                    driver,
                                    Shift.on(date, fallback.hours().orElseThrow()),
                                    vehicle,
                                    Availability.AVAILABLE)
                            : current.withVehicle(vehicle));
            filled.add(driver);
        }
        if (!filled.isEmpty()) {
            requireInvariants();
        }
        return new RosterFill(filled, skipped);
    }

    /**
     * Returns why {@code fallback} can't fill the driver's unset values, or empty when it can. The
     * caller has already left out a driver with nothing to fill, and one who is not on the roster
     * and has a day off.
     */
    private Optional<DomainError> findReasonToSkip(
            RosterDefault fallback, @Nullable RosterEntry current, Set<VehicleId> activeVehicles) {
        if (fallback.driverActiveState() != ActiveState.ACTIVE) {
            return Optional.of(new NotAnActiveDriver(fallback.driver()));
        }
        if (current == null) {
            try {
                Shift.on(date, fallback.hours().orElseThrow());
            } catch (RuleViolation skippedHour) {
                // The shift's refusal is the reason this driver is skipped, so it is reported, not thrown.
                return Optional.of(skippedHour.error());
            }
        }
        if (!activeVehicles.contains(fallback.vehicle())) {
            return Optional.of(new VehicleNotActive(fallback.vehicle()));
        }
        return findDriverOf(fallback.vehicle()).map(holder -> new VehicleAlreadyAssigned(fallback.vehicle(), holder));
    }

    /**
     * Sets a driver's shift on this date (FR-54). A driver not yet on the roster is added,
     * available, with their vehicle not set, so a later fill may give them their default vehicle
     * (FR-79). A driver already on it keeps their vehicle and availability.
     *
     * @param driver the driver
     * @param hours the shift's wall-clock hours, placed on this date
     * @param activeState whether the driver is active and their account holds the Driver role
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), {@link
     *     NotAnActiveDriver} when the driver is not active, or {@link NonexistentLocalTime} when
     *     the shift starts or ends in the hour the clock skips on this date (BR-111)
     */
    public void changeShift(AccountId driver, ShiftHours hours, ActiveState activeState, LocalDate today) {
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(hours, "hours");
        Objects.requireNonNull(activeState, "activeState");
        requireNotPast(today);
        requireActiveDriver(driver, activeState);
        Shift shift = Shift.on(date, hours);
        addOrReplaceEntry(findEntry(driver)
                .map(current -> current.withShift(shift))
                .orElseGet(() -> new RosterEntry(driver, shift, new RosterVehicle.NotSet(), Availability.AVAILABLE)));
        requireInvariants();
    }

    /**
     * Gives a rostered driver a vehicle for this date (FR-54). Giving them the vehicle they already
     * drive changes nothing.
     *
     * @param driver the driver
     * @param vehicle the vehicle
     * @param driverActiveState whether the driver is active and their account holds the Driver role
     * @param vehicleActiveState whether the vehicle is active, from {@link
     *     com.dispatchflow.fleet.domain.register.FleetRegister#activeStateOf}
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), {@link
     *     NotAnActiveDriver}, {@link VehicleNotActive}, {@link DriverNotRostered} when the driver
     *     has no shift this date, {@link VehicleAlreadyAssigned} when another driver drives the
     *     vehicle, or {@link DriverAlreadyHasVehicle} when the driver drives another vehicle
     */
    public void assignVehicle(
            AccountId driver,
            VehicleId vehicle,
            ActiveState driverActiveState,
            ActiveState vehicleActiveState,
            LocalDate today) {
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(driverActiveState, "driverActiveState");
        Objects.requireNonNull(vehicleActiveState, "vehicleActiveState");
        requireNotPast(today);
        requireActiveDriver(driver, driverActiveState);
        requireActiveVehicle(vehicle, vehicleActiveState);
        RosterEntry entry = requireEntry(driver);
        if (entry.drives(vehicle)) {
            return;
        }
        Optional<AccountId> holder = findDriverOf(vehicle);
        if (holder.isPresent()) {
            throw new RuleViolation(new VehicleAlreadyAssigned(vehicle, holder.get()));
        }
        Optional<VehicleId> own = entry.drivenVehicle();
        if (own.isPresent()) {
            throw new RuleViolation(new DriverAlreadyHasVehicle(driver, own.get()));
        }
        addOrReplaceEntry(entry.withVehicle(new RosterVehicle.Assigned(vehicle)));
        requireInvariants();
    }

    /**
     * Records that a rostered driver drives no vehicle on this date; they still work their shift.
     * The choice counts as set, so a fill leaves it alone (FR-79).
     *
     * @param driver the driver
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), or {@link
     *     DriverNotRostered} when the driver has no shift this date
     */
    public void unassignVehicle(AccountId driver, LocalDate today) {
        requireNotPast(today);
        addOrReplaceEntry(requireEntry(driver).withVehicle(new RosterVehicle.NoVehicle()));
        requireInvariants();
    }

    /**
     * Marks a rostered driver unavailable for the rest of this date (FR-82). Only a person then
     * starts a re-optimization (FR-332).
     *
     * @param driver the driver
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), or {@link
     *     DriverNotRostered} when the driver has no shift this date
     */
    public void markDriverUnavailable(AccountId driver, LocalDate today) {
        requireNotPast(today);
        addOrReplaceEntry(requireEntry(driver).withAvailability(Availability.UNAVAILABLE));
        requireInvariants();
    }

    /**
     * Marks a rostered driver available again, effective from the next solve or re-optimization
     * (FR-300).
     *
     * @param driver the driver
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), or {@link
     *     DriverNotRostered} when the driver has no shift this date
     */
    public void markDriverAvailable(AccountId driver, LocalDate today) {
        requireNotPast(today);
        addOrReplaceEntry(requireEntry(driver).withAvailability(Availability.AVAILABLE));
        requireInvariants();
    }

    /**
     * Marks a vehicle unavailable on this date, whether or not anyone drives it: during the day
     * (FR-07), or before it starts (FR-301). The vehicle keeps its driver, and a plan with a route
     * that uses it can't be published (BR-20).
     *
     * @param vehicle the vehicle
     * @param activeState whether the vehicle is active, from {@link
     *     com.dispatchflow.fleet.domain.register.FleetRegister#activeStateOf}
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142), or {@link
     *     VehicleNotActive} when the vehicle is retired or the register doesn't hold it
     */
    public void markVehicleUnavailable(VehicleId vehicle, ActiveState activeState, LocalDate today) {
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(activeState, "activeState");
        requireNotPast(today);
        requireActiveVehicle(vehicle, activeState);
        if (!unavailableVehicles.contains(vehicle)) {
            unavailableVehicles.add(vehicle);
        }
        requireInvariants();
    }

    /**
     * Marks a vehicle available again, effective from the next solve or re-optimization (FR-300).
     *
     * @param vehicle the vehicle
     * @param today the current date in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link DateInPast} for a past date (BR-142)
     */
    public void markVehicleAvailable(VehicleId vehicle, LocalDate today) {
        Objects.requireNonNull(vehicle, "vehicle");
        requireNotPast(today);
        unavailableVehicles.remove(vehicle);
        requireInvariants();
    }

    /**
     * Whether a vehicle is marked unavailable on this date.
     *
     * @param vehicle the vehicle
     * @return {@code true} once marked, until marked available again
     */
    public boolean isUnavailable(VehicleId vehicle) {
        Objects.requireNonNull(vehicle, "vehicle");
        return unavailableVehicles.contains(vehicle);
    }

    /**
     * Moves a vehicle to the driver a route was handed to, so the roster follows the plan (FR-191).
     * Planning's listener on {@code RouteHandedOver} calls it after the hand-over was checked with
     * {@link #checkAssignable}; so whether the new driver is active and available is not checked
     * again, and a repeated delivery that finds the vehicle already moved changes nothing. If
     * {@code from} drove the vehicle, they are left with no vehicle, as a set value, so a fill
     * doesn't give them their default. If nobody drove it, {@code from}'s entry stays as it is.
     *
     * <p>It takes no today and accepts a past date: the plan has already moved the route, and the
     * event may arrive just after midnight (BR-142).
     *
     * @param vehicle the handed-over route's vehicle
     * @param from the driver the route was taken from
     * @param to the driver the route was handed to
     * @throws RuleViolation with {@link VehicleAlreadyAssigned} when a driver other than {@code
     *     from} and {@code to} now drives the vehicle, {@link DriverNotRostered} when {@code to}
     *     has no shift this date, or {@link DriverAlreadyHasVehicle} when {@code to} drives
     *     another vehicle
     */
    public void moveVehicleWithRoute(VehicleId vehicle, AccountId from, AccountId to) {
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Optional<AccountId> holder = findDriverOf(vehicle);
        if (holder.filter(to::equals).isPresent()) {
            return;
        }
        if (holder.isPresent() && !holder.get().equals(from)) {
            throw new RuleViolation(new VehicleAlreadyAssigned(vehicle, holder.get()));
        }
        RosterEntry receiver = requireEntry(to);
        Optional<VehicleId> own = receiver.drivenVehicle();
        if (own.isPresent()) {
            throw new RuleViolation(new DriverAlreadyHasVehicle(to, own.get()));
        }
        holder.ifPresent(giver -> addOrReplaceEntry(requireEntry(giver).withVehicle(new RosterVehicle.NoVehicle())));
        addOrReplaceEntry(receiver.withVehicle(new RosterVehicle.Assigned(vehicle)));
        requireInvariants();
    }

    /**
     * Whether a driver can take a vehicle on this date, as a hand-over needs (FR-302): they are
     * active, on the roster, available, and drive no other vehicle. It changes nothing.
     *
     * @param vehicle the vehicle the route is driven with
     * @param driver the driver it would go to
     * @param activeState Access's answer on the account combined with the driver record's state
     *     (ADR-062)
     * @return {@link Assignability.Assignable} with the driver's shift, or {@link
     *     Assignability.NotAssignable} with {@link NotAnActiveDriver}, {@link DriverNotRostered},
     *     {@link DriverMarkedUnavailable} or {@link DriverAlreadyHasVehicle}
     */
    public Assignability checkAssignable(VehicleId vehicle, AccountId driver, ActiveState activeState) {
        Objects.requireNonNull(vehicle, "vehicle");
        Objects.requireNonNull(driver, "driver");
        Objects.requireNonNull(activeState, "activeState");
        if (activeState != ActiveState.ACTIVE) {
            return new Assignability.NotAssignable(new NotAnActiveDriver(driver));
        }
        Optional<RosterEntry> found = findEntry(driver);
        if (found.isEmpty()) {
            return new Assignability.NotAssignable(new DriverNotRostered(driver));
        }
        RosterEntry entry = found.get();
        if (entry.availability() == Availability.UNAVAILABLE) {
            return new Assignability.NotAssignable(new DriverMarkedUnavailable(driver));
        }
        Optional<VehicleId> other = entry.drivenVehicle().filter(own -> !own.equals(vehicle));
        if (other.isPresent()) {
            return new Assignability.NotAssignable(new DriverAlreadyHasVehicle(driver, other.get()));
        }
        return new Assignability.Assignable(entry.shift());
    }

    /**
     * A driver's entry on this date.
     *
     * @param driver the driver
     * @return their entry, or empty when they are not on the roster
     */
    public Optional<RosterEntry> entryOf(AccountId driver) {
        return findEntry(Objects.requireNonNull(driver, "driver"));
    }

    private OptionalInt indexOf(AccountId driver) {
        return IntStream.range(0, entries.size())
                .filter(index -> entries.get(index).driver().equals(driver))
                .findFirst();
    }

    private Optional<RosterEntry> findEntry(AccountId driver) {
        OptionalInt index = indexOf(driver);
        return index.isPresent() ? Optional.of(entries.get(index.getAsInt()).toRosterEntry()) : Optional.empty();
    }

    /** Replaces the driver's entry where it stands, or adds a driver not yet rostered at the end. */
    private void addOrReplaceEntry(RosterEntry entry) {
        StoredRosterEntry stored = new StoredRosterEntry(entry);
        indexOf(entry.driver()).ifPresentOrElse(index -> entries.set(index, stored), () -> entries.add(stored));
    }

    private Optional<AccountId> findDriverOf(VehicleId vehicle) {
        return entries().stream()
                .filter(entry -> entry.drives(vehicle))
                .map(RosterEntry::driver)
                .findFirst();
    }

    private RosterEntry requireEntry(AccountId driver) {
        return findEntry(Objects.requireNonNull(driver, "driver"))
                .orElseThrow(() -> new RuleViolation(new DriverNotRostered(driver)));
    }

    private void requireNotPast(LocalDate today) {
        if (date.isBefore(today)) {
            throw new RuleViolation(new DateInPast(date));
        }
    }

    private static void requireActiveDriver(AccountId driver, ActiveState activeState) {
        if (activeState != ActiveState.ACTIVE) {
            throw new RuleViolation(new NotAnActiveDriver(driver));
        }
    }

    private static void requireActiveVehicle(VehicleId vehicle, ActiveState activeState) {
        if (activeState != ActiveState.ACTIVE) {
            throw new RuleViolation(new VehicleNotActive(vehicle));
        }
    }
}
