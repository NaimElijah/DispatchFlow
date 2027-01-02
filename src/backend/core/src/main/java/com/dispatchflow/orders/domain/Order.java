package com.dispatchflow.orders.domain;

import com.dispatchflow.orders.domain.OrdersError.AlreadyOnThatDate;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.OrdersError.NoServiceTime;
import com.dispatchflow.orders.domain.OrdersError.OnlyFailedOrDroppedOrdersArePutBack;
import com.dispatchflow.orders.domain.OrdersError.OrderAlreadyCancelled;
import com.dispatchflow.orders.domain.OrdersError.OrderAnonymized;
import com.dispatchflow.orders.domain.OrdersError.RetentionNotOver;
import com.dispatchflow.orders.domain.OrdersError.StopAlreadyHasFact;
import com.dispatchflow.orders.domain.OrdersError.WindowNotOnDate;
import com.dispatchflow.orders.events.OrderCancelled;
import com.dispatchflow.orders.events.OrderPutBack;
import com.dispatchflow.orders.events.OrderRescheduled;
import com.dispatchflow.shared.AggregateRoot;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalColumn;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.SharedKernelError.NonexistentLocalTime;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Goods to deliver to a customer on a date (DL §4.3, §17). It owns the rules about one order:
 *
 * <ul>
 *   <li>the date it is placed on or moved to isn't past (BR-116) or more than a year ahead
 *       (BR-141);
 *   <li>its window lies on its date (BR-35), and it has a service time (BR-124);
 *   <li>it can't be changed, rescheduled or cancelled once the current attempt's stop has a fact,
 *       an arrival or an outcome (BR-92);
 *   <li>a cancelled order stays cancelled;
 *   <li>only a failed or dropped order is put back, starting the next attempt (FR-75, FR-258).
 * </ul>
 *
 * <p>It tells the other contexts when it is cancelled, moved to another date, or put back onto
 * another date. With a {@link DateCapacity} it also keeps a date's orders within the limit (BR-101,
 * BR-113) and their references unique (FR-211, ADR-102).
 *
 * <p>Whether it is planned, dropped, delivered or failed is not stored here: {@link
 * OrderStatus#derive} works it out from what the order, Planning and Live Operations each say (DL
 * §9.6).
 *
 * <p>Its recipient, delivery note, access details and outside reference are personal data, removed
 * 90 days after its date (NFR-257).
 *
 * <p>It is mapped for JPA (ADR-126) in {@code orders.customer_order}, because PostgreSQL reserves
 * {@code order}: its key is its ID's UUID, its {@link State} a kind and the cancellation's time,
 * and its recipient and access details nullable columns of their own. Every command checks all its
 * rules before it changes anything, and every change ends by checking the invariants at rest.
 */
@Entity
@Table(schema = "orders", name = "customer_order")
public class Order extends AggregateRoot implements PersonalData {

    /** Days after its date that an order's personal fields are kept (NFR-257). */
    public static final int RETENTION_DAYS = 90;

    /** The most years after today an order's date may lie (BR-141). */
    private static final int MOST_YEARS_AHEAD = 1;

    /** Whether the order is active or cancelled (DL §4.3). A cancelled order stays cancelled. */
    public sealed interface State {

        /** The order isn't cancelled. It may already have an outcome. */
        record Active() implements State {}

        /**
         * The order was cancelled (FR-58); late reports are judged against the time (BR-88,
         * BR-130).
         *
         * @param at when it was cancelled
         */
        record Cancelled(Instant at) implements State {

            /** Checks the time is given. */
            public Cancelled {
                Objects.requireNonNull(at, "at");
            }
        }
    }

    /** Which {@link State} an order is in. */
    private enum StateKind {
        ACTIVE,
        CANCELLED
    }

    @Id
    private UUID id;

    private CustomerId customer;

    private DeliveryDate date;

    @Embedded
    private TimeWindow window;

    @Column(name = "weight_kg")
    private Weight weight;

    @Column(name = "volume_l")
    private Volume volume;

    @Column(name = "service_time_seconds")
    private ServiceTime serviceTime;

    private Priority priority;

    private boolean leaveAtDoor;

    @Column(name = "reference")
    @PersonalColumn
    private @Nullable ExternalReference externalReference;

    @PersonalColumn
    private @Nullable ContactName recipientName;

    @PersonalColumn
    private @Nullable PhoneNumber recipientPhone;

    @PersonalColumn
    private @Nullable DriverNote note;

    @PersonalColumn
    private @Nullable Floor floor;

    @PersonalColumn
    private @Nullable Apartment apartment;

    @PersonalColumn
    private @Nullable EntranceCode entranceCode;

    private Attempt attempt;

    @Enumerated(EnumType.STRING)
    private StateKind state;

    /** When a cancelled order was cancelled; null while active. */
    private @Nullable Instant cancelledAt;

    private boolean anonymized;

    /**
     * When the order joined its date: placed on it, rescheduled to it, or put back onto it from
     * another date (BR-71).
     */
    private Instant placedAt;

    private Instant lastChangedAt;

    /** For Hibernate, which sets the fields from the stored row and then runs {@link #checkStored}. */
    protected Order() {}

    private Order(
            OrderId id,
            CustomerId customer,
            DeliveryDate date,
            TimeWindow window,
            ServiceTime serviceTime,
            OrderDetails details,
            Instant now) {
        this.id = id.value();
        this.customer = customer;
        this.date = date;
        this.window = window;
        this.weight = details.weight();
        this.volume = details.volume();
        this.serviceTime = serviceTime;
        this.priority = details.priority();
        this.leaveAtDoor = details.leaveAtDoor();
        this.externalReference = details.reference().orElse(null);
        storeRecipient(details.recipient());
        this.note = details.note().orElse(null);
        storeAccessDetails(details.access());
        this.attempt = Attempt.FIRST;
        this.state = StateKind.ACTIVE;
        this.placedAt = now;
        this.lastChangedAt = now;
    }

    /**
     * Places a new order on the capacity's date (FR-09, FR-11).
     *
     * @param id the new order's ID
     * @param customer its customer
     * @param details what it is placed with
     * @param defaults its customer's defaults, for a window or service time not given (BR-49,
     *     BR-124)
     * @param capacity the date's uncancelled orders, read under the date's lock; the order takes its
     *     date
     * @param today today in {@code Asia/Jerusalem}
     * @param now the time of placing: the time it joined its date (BR-71) and its first change time
     * @return the order, never saved, with no event
     * @throws RuleViolation with the first of, in this order: {@link DateInPast} (BR-116) or {@link
     *     DateTooFarAhead} (BR-141); {@link NonexistentLocalTime} when the default window falls in the
     *     hour the clock skips on the date (BR-111), or {@link WindowNotOnDate} (BR-35); {@link
     *     NoServiceTime} (BR-124); {@link DuplicateOrderReference} (FR-211); {@link DateFull} (BR-101)
     */
    public static Order place(
            OrderId id,
            CustomerId customer,
            OrderDetails details,
            OrderDefaults defaults,
            DateCapacity capacity,
            LocalDate today,
            Instant now) {
        List<DomainError> problems =
                new ArrayList<>(problemsPlacing(details, Optional.of(defaults), capacity.date(), today));
        problems.addAll(problemsJoiningDate(capacity, Optional.of(id), details.reference()));
        if (!problems.isEmpty()) {
            throw new RuleViolation(problems.get(0));
        }
        return createFromCheckedDetails(id, customer, capacity.date(), details, defaults, now);
    }

    /**
     * Returns what is wrong with a new order's date, window and service time: every error, not just
     * the first, so an import row lists them all (ADR-086). It needs neither the date's other
     * orders nor any time but {@code today}. Without defaults, as for a row whose address matches
     * several customers, the window is checked only when given and the service time not at all.
     */
    static List<DomainError> problemsPlacing(
            OrderDetails details, Optional<OrderDefaults> defaults, DeliveryDate date, LocalDate today) {
        List<DomainError> problems = new ArrayList<>();
        problemWithDate(date, today).ifPresent(problems::add);
        try {
            Optional<TimeWindow> window = details.window()
                    .or(() -> defaults.map(known -> known.window().on(date)));
            window.filter(given -> !given.date().equals(date))
                    .ifPresent(offDate -> problems.add(new WindowNotOnDate(offDate, date)));
        } catch (RuleViolation skippedHour) {
            // The default window can't exist on this date: listed beside the row's other refusals.
            problems.add(skippedHour.error());
        }
        defaults.filter(known -> details.serviceTime().or(known::serviceTime).isEmpty())
                .ifPresent(known -> problems.add(new NoServiceTime()));
        return List.copyOf(problems);
    }

    /**
     * What is wrong with a date an order would join: it is past (BR-116), or more than a year after
     * today (BR-141). Placing, rescheduling, putting back and an import's rows all ask it, so none
     * takes a date another refuses. A year after 29 February is 28 February.
     */
    private static Optional<OrdersError> problemWithDate(DeliveryDate date, LocalDate today) {
        if (date.isBefore(today)) {
            return Optional.of(new DateInPast(date));
        }
        DeliveryDate latest = DeliveryDate.of(today.plusYears(MOST_YEARS_AHEAD));
        return date.compareTo(latest) > 0 ? Optional.of(new DateTooFarAhead(date, latest)) : Optional.empty();
    }

    /**
     * Returns what stops an order from joining a date, as the date's {@link DateCapacity} shows it:
     * another order of the date has its reference (FR-211), or the date is full. An order already
     * among the date's orders doesn't count again (BR-113).
     */
    static List<OrdersError> problemsJoiningDate(
            DateCapacity capacity, Optional<OrderId> self, Optional<ExternalReference> reference) {
        List<OrdersError> problems = new ArrayList<>();
        if (reference
                .filter(ref -> capacity.isReferenceTakenByAnother(ref, self))
                .isPresent()) {
            problems.add(new DuplicateOrderReference(capacity.date()));
        }
        boolean alreadyCounted = self.filter(capacity::holds).isPresent();
        if (!alreadyCounted && capacity.orderCount() >= DateCapacity.LIMIT) {
            problems.add(new DateFull(capacity.date(), DateCapacity.LIMIT));
        }
        return List.copyOf(problems);
    }

    /** Builds an order whose rules were checked, by {@link #place} or an import's confirmation. */
    static Order createFromCheckedDetails(
            OrderId id,
            CustomerId customer,
            DeliveryDate date,
            OrderDetails details,
            OrderDefaults defaults,
            Instant now) {
        ServiceTime serviceTime = details.serviceTime()
                .or(defaults::serviceTime)
                .orElseThrow(() -> new RuleViolation(new NoServiceTime()));
        Order order = new Order(id, customer, date, windowOf(details, defaults, date), serviceTime, details, now);
        order.requireInvariants();
        return order;
    }

    private static TimeWindow windowOf(OrderDetails details, OrderDefaults defaults, DeliveryDate date) {
        return details.window().orElseGet(() -> defaults.window().on(date));
    }

    /**
     * Checks the order as Hibernate loaded it against the invariants at rest (ADR-126 decision 8):
     * its window lies on its date, an anonymized order holds no personal field, it was not
     * cancelled after its last change, and it did not join its date after its last change.
     *
     * @throws StoredStateInvalid when the stored state breaks one of them
     */
    @PostLoad
    void checkStored() {
        brokenRule().ifPresent(broken -> {
            throw new StoredStateInvalid(Order.class, broken);
        });
    }

    /** The first invariant at rest the order breaks, if any: those {@link #checkStored} names. */
    private Optional<String> brokenRule() {
        if (!window.date().equals(date)) {
            return Optional.of("the window lies off the order's date");
        }
        boolean holdsPersonalFields =
                !recipient().equals(Recipient.NONE) || note != null || access().isGiven() || externalReference != null;
        if (anonymized && holdsPersonalFields) {
            return Optional.of("an anonymized order holds a personal field");
        }
        if (cancelledAt != null && cancelledAt.isAfter(lastChangedAt)) {
            return Optional.of("the order was cancelled after its last change");
        }
        if (placedAt.isAfter(lastChangedAt)) {
            return Optional.of("the order joined its date after its last change");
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
            throw new AssertionError("an order command left a state that breaks: " + broken);
        });
    }

    /**
     * Changes the order's fields other than its date and reference (FR-57). On a published plan the
     * change reaches the route through a re-optimization (FR-206). Once publishing and
     * re-optimization are built, the last change time tells them that the order changed (FR-397,
     * BR-82).
     *
     * @param change the new values
     * @param progress what has happened at its stop, from Live Operations
     * @param now the time of the change; a time before the order joined its date, from a clock that
     *     stepped back, is recorded as the joining's, so it never changed before it joined (ADR-115)
     * @throws RuleViolation with {@link OrderAnonymized}, {@link OrderAlreadyCancelled}, {@link
     *     StopAlreadyHasFact} (BR-92) or {@link WindowNotOnDate} (BR-35), in that order
     */
    public void change(OrderChange change, StopState progress, Instant now) {
        requireChangeable(progress);
        if (!change.window().date().equals(date)) {
            throw new RuleViolation(new WindowNotOnDate(change.window(), date));
        }
        window = change.window();
        weight = change.weight();
        volume = change.volume();
        serviceTime = change.serviceTime();
        priority = change.priority();
        leaveAtDoor = change.leaveAtDoor();
        storeRecipient(change.recipient());
        note = change.note().orElse(null);
        storeAccessDetails(change.access());
        lastChangedAt = laterOfNowAndJoiningTime(now);
        requireInvariants();
    }

    /**
     * Moves the order to another date, with a window on that date (FR-57, FR-315). Its reference is
     * checked there exactly as a new order's (ADR-102), and it needs room there (BR-113). It joins
     * the new date now, so a plan solved for that date before the move doesn't hold it (BR-71).
     *
     * @param window the window on the new date
     * @param target the new date's uncancelled orders, read under its lock
     * @param progress what has happened at its stop, from Live Operations
     * @param today today in {@code Asia/Jerusalem}
     * @param now the time of the move
     * @throws RuleViolation with the first of, in this order: {@link OrderAnonymized}, {@link
     *     OrderAlreadyCancelled}, {@link StopAlreadyHasFact} (BR-92), {@link AlreadyOnThatDate},
     *     {@link DateInPast} (BR-116) or {@link DateTooFarAhead} (BR-141), {@link WindowNotOnDate}
     *     (BR-35), {@link DuplicateOrderReference} (FR-211), {@link DateFull} (BR-101)
     */
    public void reschedule(TimeWindow window, DateCapacity target, StopState progress, LocalDate today, Instant now) {
        requireChangeable(progress);
        DeliveryDate to = target.date();
        if (to.equals(date)) {
            throw new RuleViolation(new AlreadyOnThatDate(date));
        }
        requireCanJoinDate(window, target, today);
        DeliveryDate from = date;
        date = to;
        this.window = window;
        placedAt = now;
        lastChangedAt = now;
        requireInvariants();
        raise(
                OrderRescheduled.class,
                id,
                eventId -> new OrderRescheduled(eventId, now, id(), from, to, attempt.number()));
    }

    /**
     * Cancels the order (FR-58) and raises {@code OrderCancelled}. Once Planning's listener for it
     * is built, Planning takes the order's stop or drop off a ready or published plan at once
     * (FR-207, FR-316).
     *
     * @param progress what has happened at its stop, from Live Operations
     * @param now the time of the cancellation; a time before the order joined its date, from a
     *     clock that stepped back, is recorded as the joining's, in its state and its event (ADR-115)
     * @throws RuleViolation with {@link OrderAnonymized}, {@link OrderAlreadyCancelled} or {@link
     *     StopAlreadyHasFact} (BR-92), in that order
     */
    public void cancel(StopState progress, Instant now) {
        requireChangeable(progress);
        Instant at = laterOfNowAndJoiningTime(now);
        state = StateKind.CANCELLED;
        cancelledAt = at;
        lastChangedAt = at;
        requireInvariants();
        raise(OrderCancelled.class, id, eventId -> new OrderCancelled(eventId, at, id(), date, attempt.number()));
    }

    /**
     * Puts a failed or dropped order back, for today's re-optimization or on another date, as its
     * next attempt (FR-75, FR-258, BR-94, BR-95). The earlier attempt's outcome stays as recorded.
     * On its own date it doesn't count again toward the limit (BR-113) and raises no event; on
     * another date its reference is checked as a new order's (ADR-102), and it raises {@link
     * OrderPutBack}. Once Planning's listener for that event is built, Planning takes the old
     * attempt's drop off the old date's ready plan (ADR-115). Only a move to another date sets the
     * time it joined its date (BR-71): on its own date it never left it.
     *
     * @param placement where Planning holds the current attempt
     * @param progress what has happened at its stop, from Live Operations
     * @param window the window on the target date
     * @param target the target date's uncancelled orders, read under its lock
     * @param today today in {@code Asia/Jerusalem}
     * @param now the time of the put-back; on its own date, a time before the order joined it, from a
     *     clock that stepped back, is recorded as the joining's (ADR-115)
     * @throws RuleViolation with the first of, in this order: {@link OrderAnonymized}, {@link
     *     OrderAlreadyCancelled}, {@link OnlyFailedOrDroppedOrdersArePutBack}, {@link DateInPast}
     *     (BR-116) or {@link DateTooFarAhead} (BR-141), {@link WindowNotOnDate} (BR-35), {@link
     *     DuplicateOrderReference} (FR-211), {@link DateFull} (BR-101)
     */
    public void putBack(
            Placement placement,
            StopState progress,
            TimeWindow window,
            DateCapacity target,
            LocalDate today,
            Instant now) {
        requireUncancelled();
        OrderStatus status = OrderStatus.derive(this, placement, progress);
        if (status != OrderStatus.FAILED && status != OrderStatus.DROPPED) {
            throw new RuleViolation(new OnlyFailedOrDroppedOrdersArePutBack(status));
        }
        requireCanJoinDate(window, target, today);
        DeliveryDate from = date;
        DeliveryDate to = target.date();
        Attempt ended = attempt;
        if (!to.equals(from)) {
            placedAt = now;
        }
        date = to;
        this.window = window;
        attempt = attempt.next();
        lastChangedAt = laterOfNowAndJoiningTime(now);
        requireInvariants();
        // On its own date the next solve or re-optimization replaces the old attempt's drop, so only
        // a move leaves another date's plan holding it (ADR-115).
        if (!to.equals(from)) {
            raise(OrderPutBack.class, id, eventId -> new OrderPutBack(eventId, now, id(), from, to, ended.number()));
        }
    }

    /**
     * Removes the order's personal fields once 90 days have passed since its date (NFR-257,
     * ADR-075): its recipient, delivery note, access details and outside reference, which an outside
     * system may build from a customer's data (ADR-102). The order and its figures stay.
     *
     * @param today today in {@code Asia/Jerusalem}
     * @throws RuleViolation with {@link OrderAnonymized} when already done, or with {@link
     *     RetentionNotOver} before the 90th day after its date
     */
    public void anonymize(LocalDate today) {
        if (anonymized) {
            throw new RuleViolation(new OrderAnonymized(id()));
        }
        if (today.isBefore(date.value().plusDays(RETENTION_DAYS))) {
            throw new RuleViolation(new RetentionNotOver());
        }
        storeRecipient(Recipient.NONE);
        note = null;
        storeAccessDetails(AccessDetails.NONE);
        externalReference = null;
        anonymized = true;
        requireInvariants();
    }

    /**
     * The time of a change; one from a clock that stepped back is recorded as the joining's, so the
     * order never changes before it joined its date (ADR-115).
     */
    private Instant laterOfNowAndJoiningTime(Instant now) {
        return now.isBefore(placedAt) ? placedAt : now;
    }

    private void requireUncancelled() {
        if (anonymized) {
            throw new RuleViolation(new OrderAnonymized(id()));
        }
        if (state == StateKind.CANCELLED) {
            throw new RuleViolation(new OrderAlreadyCancelled(id()));
        }
    }

    private void requireChangeable(StopState progress) {
        requireUncancelled();
        if (progress.hasFactFor(attempt)) {
            throw new RuleViolation(new StopAlreadyHasFact(id()));
        }
    }

    private void requireCanJoinDate(TimeWindow newWindow, DateCapacity target, LocalDate today) {
        DeliveryDate to = target.date();
        problemWithDate(to, today).ifPresent(problem -> {
            throw new RuleViolation(problem);
        });
        if (!newWindow.date().equals(to)) {
            throw new RuleViolation(new WindowNotOnDate(newWindow, to));
        }
        List<OrdersError> problems =
                problemsJoiningDate(target, Optional.of(id()), Optional.ofNullable(externalReference));
        if (!problems.isEmpty()) {
            throw new RuleViolation(problems.get(0));
        }
    }

    /**
     * The order's ID.
     *
     * @return the ID
     */
    public OrderId id() {
        return OrderId.of(id);
    }

    /**
     * The customer the order is for.
     *
     * @return the customer's ID
     */
    public CustomerId customer() {
        return customer;
    }

    /**
     * The order's delivery date.
     *
     * @return the date
     */
    public DeliveryDate date() {
        return date;
    }

    /**
     * The order's time window, on its date.
     *
     * @return the window
     */
    public TimeWindow window() {
        return window;
    }

    /**
     * The order's current attempt (FR-258).
     *
     * @return the attempt
     */
    public Attempt attempt() {
        return attempt;
    }

    /**
     * Whether the order is cancelled, which is shown beside an outcome too (BR-33).
     *
     * @return {@code true} once cancelled
     */
    public boolean isCancelled() {
        return state == StateKind.CANCELLED;
    }

    /**
     * The order's outside reference.
     *
     * @return the reference, or empty when it has none or once anonymized
     */
    public Optional<ExternalReference> reference() {
        return Optional.ofNullable(externalReference);
    }

    /**
     * When the order joined its date: placed on it, rescheduled to it, or put back to it from
     * another date. It is compared with a solve's request time to find a late order (BR-71).
     *
     * @return the time
     */
    public Instant placedAt() {
        return placedAt;
    }

    /**
     * When the order was last placed, changed, moved, cancelled or put back (FR-397, BR-82).
     *
     * @return the time
     */
    public Instant lastChangedAt() {
        return lastChangedAt;
    }

    /**
     * The order's weight demand (BR-50).
     *
     * @return the weight
     */
    public Weight weight() {
        return weight;
    }

    /**
     * The order's volume demand (BR-50).
     *
     * @return the volume
     */
    public Volume volume() {
        return volume;
    }

    /**
     * How long its stop occupies the vehicle (BR-04, BR-124).
     *
     * @return the service time
     */
    public ServiceTime serviceTime() {
        return serviceTime;
    }

    /**
     * The order's priority (BR-53).
     *
     * @return the priority
     */
    public Priority priority() {
        return priority;
    }

    /**
     * Whether the order may be left at the door (FR-364).
     *
     * @return {@code true} when it may
     */
    public boolean leaveAtDoor() {
        return leaveAtDoor;
    }

    /**
     * The order's own delivery note (FR-135).
     *
     * @return the note, or empty when it has none or once anonymized
     */
    public Optional<DriverNote> note() {
        return Optional.ofNullable(note);
    }

    /**
     * Whether the order's personal fields were removed (NFR-257).
     *
     * @return {@code true} once anonymized
     */
    public boolean isAnonymized() {
        return anonymized;
    }

    /**
     * The order's own recipient (FR-87).
     *
     * @return the recipient, or {@link Recipient#NONE} when the customer receives it or once
     *     anonymized
     */
    public Recipient recipient() {
        return new Recipient(Optional.ofNullable(recipientName), Optional.ofNullable(recipientPhone));
    }

    /**
     * The order's floor, apartment and entrance code (FR-86).
     *
     * @return the details, or {@link AccessDetails#NONE} when none was given or once anonymized
     */
    public AccessDetails access() {
        return new AccessDetails(
                Optional.ofNullable(floor), Optional.ofNullable(apartment), Optional.ofNullable(entranceCode));
    }

    /**
     * Whether the order is active or cancelled, with the cancellation's time.
     *
     * @return the state
     */
    public State state() {
        return switch (state) {
            case ACTIVE -> new State.Active();
            case CANCELLED ->
                new State.Cancelled(Objects.requireNonNull(cancelledAt, "a cancelled order has its cancellation time"));
        };
    }

    /** Sets the recipient's columns, in place. */
    private void storeRecipient(Recipient next) {
        recipientName = next.name().orElse(null);
        recipientPhone = next.phone().orElse(null);
    }

    /** Sets the access details' columns, in place. */
    private void storeAccessDetails(AccessDetails next) {
        floor = next.floor().orElse(null);
        apartment = next.apartment().orElse(null);
        entranceCode = next.entranceCode().orElse(null);
    }

    /**
     * A form that hides the order, because it holds personal data.
     *
     * @return {@code Order[redacted]}
     */
    @Override
    public String toString() {
        return "Order[redacted]";
    }
}
