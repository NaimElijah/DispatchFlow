package com.dispatchflow.orders.application.service.order;

import static com.dispatchflow.shared.RuleViolation.buildOrRefuseField;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.application.service.order.PlaceOrder.Command;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Apartment;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.EntranceCode;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.Floor;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link PlaceOrder}: it loads the customer, takes its defaults while it is
 * active, builds the form's values, reads the date's capacity under the date's lock, places the
 * order, stores it and writes the audit record of its success, all in one transaction (DL §5, §6.1,
 * TS §6.2, ADR-060, ADR-129, ADR-149). The lock is taken last of the reads and held until the
 * transaction ends, so two placings on one date can't both take its last place or one reference
 * (BR-101, FR-211). A second one waits for the lock; once it has waited 2 seconds, the call is
 * re-run, and it answers 503 when its retries are spent (ADR-136).
 */
@Transactional
public class PlaceOrderChange {

    private static final String CUSTOMER_KIND = Customer.class.getSimpleName();
    private static final long SECONDS_PER_MINUTE = 60;

    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param customers where customers are kept, for the order's defaults
     * @param orders where orders are kept, with each date's capacity
     * @param ids the source of the new order's ID
     * @param clock today and the time of placing
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public PlaceOrderChange(
            CustomerRepository customers, OrderRepository orders, IdGenerator ids, Clock clock, AuditLog auditLog) {
        this.customers = customers;
        this.orders = orders;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Builds the form's values, places the order on its date and records the success.
     *
     * @param actor the dispatcher
     * @param command what the form gives, as plain values
     * @return the new order's ID and the version its first entity tag carries
     * @throws NotFound when no customer has the ID
     * @throws RuleViolation with the first of, in this order: {@code CustomerAnonymized} or {@code
     *     CustomerRetired} (FR-193); then a value the domain refused, in the form's order — the
     *     kernel's {@code DateOutOfRange} for the date, {@code NonexistentLocalTime} then {@code
     *     InvalidTimeWindow} for the window (BR-111), {@code NonPositiveQuantity} or {@code
     *     QuantityOutOfRange} for the weight then the volume, {@code NonPositiveServiceTime} or
     *     {@code ServiceTimeTooLong}, {@code PriorityOutOfRange}, {@code TextTooLong} or {@code
     *     TextHasForbiddenCharacters} for the reference then the note, {@code BlankContactName} or a
     *     text error for the recipient's name, {@code InvalidPhoneNumber} for its phone, a text error
     *     for the floor, apartment or entrance code; then, as {@link Order#place} orders them, {@code
     *     DateInPast} (BR-116) or {@code DateTooFarAhead} (BR-141), {@code NonexistentLocalTime} for
     *     the customer's default window, {@code NoServiceTime} (BR-124), {@code
     *     DuplicateOrderReference} (FR-211) and {@code DateFull} (BR-101)
     */
    public PlacedOrder apply(Actor actor, Command command) {
        Customer customer = customers
                .find(command.customer())
                .orElseThrow(
                        () -> new NotFound(CUSTOMER_KIND, command.customer().value()));
        OrderDefaults defaults = customer.requireDefaultsForNewOrder();
        DeliveryDate date = DeliveryDate.of(command.date());
        OrderDetails details = toOrderDetails(command, date);
        DateCapacity capacity = orders.readCapacityUnderLock(date);
        Instant now = clock.now();
        Order order =
                Order.place(OrderId.of(ids.next()), customer.id(), details, defaults, capacity, clock.today(), now);
        orders.add(order);
        auditLog.recordSuccess(actor.callContext(), now, List.of(AuditedRecord.of(order.id())));
        return new PlacedOrder(order.id(), order.version());
    }

    /**
     * The form's values, built in the order the contract lists their fields, so the first one the
     * domain refuses is the first in the form. A refused text or phone names its field, since five of
     * the texts are refused with the same error (ADR-215). Leave-at-door orders are not in the Alpha,
     * so none is placed (FR-364).
     */
    private static OrderDetails toOrderDetails(Command command, DeliveryDate date) {
        Optional<TimeWindow> window = command.window().map(given -> TimeWindow.on(date, given.start(), given.end()));
        Weight weight = Weight.kilograms(command.weightKilograms());
        Volume volume = Volume.litres(command.volumeLitres());
        Optional<ServiceTime> serviceTime =
                command.serviceTimeMinutes().map(minutes -> ServiceTime.ofSeconds(minutes * SECONDS_PER_MINUTE));
        Priority priority = command.priority().map(Priority::of).orElseGet(Priority::byDefault);
        Optional<ExternalReference> reference =
                buildOrRefuseField("reference", () -> command.reference().flatMap(ExternalReference::of));
        Optional<DriverNote> note =
                buildOrRefuseField("note", () -> command.note().flatMap(DriverNote::of));
        Optional<ContactName> recipientName = buildOrRefuseField(
                "recipientName", () -> command.recipientName().map(ContactName::of));
        Optional<PhoneNumber> recipientPhone = buildOrRefuseField(
                "recipientPhone", () -> command.recipientPhone().map(PhoneNumber::parse));
        AccessDetails access = new AccessDetails(
                buildOrRefuseField("floor", () -> command.floor().flatMap(Floor::of)),
                buildOrRefuseField("apartment", () -> command.apartment().flatMap(Apartment::of)),
                buildOrRefuseField("entranceCode", () -> command.entranceCode().flatMap(EntranceCode::of)));
        return new OrderDetails(
                window,
                weight,
                volume,
                serviceTime,
                priority,
                false,
                reference,
                new Recipient(recipientName, recipientPhone),
                note,
                access);
    }
}
