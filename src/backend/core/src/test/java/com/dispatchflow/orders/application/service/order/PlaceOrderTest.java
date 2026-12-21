package com.dispatchflow.orders.application.service.order;

import static com.dispatchflow.orders.domain.CustomerBuilder.aCustomer;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.ErrorCode;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryOrderRepository;
import com.dispatchflow.orders.application.service.order.PlaceOrder.Command;
import com.dispatchflow.orders.application.service.order.PlaceOrder.ProposedWindow;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.DriverNote;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrdersError.CustomerRetired;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.SharedKernelError.InvalidPhoneNumber;
import com.dispatchflow.shared.TimeWindow;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.SequentialIds;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Placing an order through the form (FR-09, FR-211, BR-49, BR-53, BR-101, BR-113, BR-116, BR-124),
 * against in-memory customers and orders and the real audit log over an in-memory store: the change
 * places the order on the date's capacity, read under its lock, stores it and records its success,
 * and the use case records each refusal, naming the customer, once the change has refused (ADR-110,
 * ADR-149, ADR-150).
 */
class PlaceOrderTest {

    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final Instant RETIRED = Instant.parse("2026-01-01T08:00:00Z");
    private static final long ID_PREFIX = 0x0190a5e2_0000_7202L;
    private static final OrderId FIRST_ORDER = OrderId.of(SequentialIds.nth(ID_PREFIX, 1));
    private static final String REFERENCE = "SHOP-1001";

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private PlaceOrder placeOrder() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        PlaceOrderChange change =
                new PlaceOrderChange(customers, orders, new SequentialIds(ID_PREFIX), clock, auditLog);
        return new PlaceOrder(change, auditLog, clock);
    }

    private Customer held(Customer customer) {
        customers.holding(customer);
        return customer;
    }

    /** The form at its barest: no window, service time, priority or text, so the defaults apply. */
    private static Command bare(CustomerId customer, LocalDate date) {
        return new Command(
                customer,
                date,
                Optional.empty(),
                new BigDecimal("12.5"),
                new BigDecimal("40"),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    private static Command withReference(CustomerId customer, LocalDate date) {
        Command bare = bare(customer, date);
        return new Command(
                customer,
                date,
                bare.window(),
                bare.weightKilograms(),
                bare.volumeLitres(),
                bare.serviceTimeMinutes(),
                bare.priority(),
                Optional.of(REFERENCE),
                bare.note(),
                bare.recipientName(),
                bare.recipientPhone(),
                bare.floor(),
                bare.apartment(),
                bare.entranceCode());
    }

    private static DateCapacity dateWith(LocalDate date, int count) {
        return DateCapacity.readUnderLock(
                DeliveryDate.of(date),
                IntStream.rangeClosed(1, count)
                        .mapToObj(n -> new DateCapacity.DatedOrder(OrderId.of(new UUID(0, n)), Optional.empty()))
                        .toList());
    }

    @Test
    void GivenAnOrderWithNoWindow_WhenPlaced_ThenItTakesTheCustomersDefaultWindow() {
        Customer customer = held(aCustomer().build());
        DeliveryDate date = DeliveryDate.of(TOMORROW);

        PlacedOrder placed = placeOrder().place(dispatcher, bare(customer.id(), TOMORROW));

        Order stored = orders.get(placed.order()).orElseThrow();
        assertThat(stored.window()).isEqualTo(customer.orderDefaults().window().on(date));
        assertThat(stored.serviceTime())
                .isEqualTo(customer.orderDefaults().serviceTime().orElseThrow());
        assertThat(stored.priority()).isEqualTo(Priority.byDefault());
        assertThat(stored.leaveAtDoor()).isFalse();
        assertThat(stored.reference()).isEmpty();
        assertThat(stored.recipient()).isEqualTo(Recipient.NONE);
        assertThat(stored.access()).isEqualTo(AccessDetails.NONE);
    }

    @Test
    void GivenAValidForm_WhenPlaced_ThenTheOrderJoinsItsDateUnderTheLockAndOneSucceededRecordNamesIt() {
        Customer customer = held(aCustomer().build());

        PlacedOrder placed = placeOrder().place(dispatcher, bare(customer.id(), TOMORROW));

        assertThat(placed).isEqualTo(new PlacedOrder(FIRST_ORDER, Version.of(0)));
        Order stored = orders.get(FIRST_ORDER).orElseThrow();
        assertThat(stored.customer()).isEqualTo(customer.id());
        assertThat(stored.date()).isEqualTo(DeliveryDate.of(TOMORROW));
        assertThat(stored.placedAt()).isEqualTo(NOW);
        assertThat(stored.lastChangedAt()).isEqualTo(NOW);
        assertThat(orders.locked()).containsExactly(DeliveryDate.of(TOMORROW));
        assertRecorded(AuditOutcome.succeeded(), NamedRecord.of(FIRST_ORDER));
    }

    @Test
    void GivenEveryFieldOfTheForm_WhenPlaced_ThenTheOrderHoldsThemBuilt() {
        Customer customer = held(aCustomer().build());
        Command full = new Command(
                customer.id(),
                TOMORROW,
                Optional.of(new ProposedWindow(LocalTime.of(10, 0), LocalTime.of(12, 30))),
                new BigDecimal("3.25"),
                new BigDecimal("7"),
                Optional.of(4),
                Optional.of(1),
                Optional.of(REFERENCE),
                Optional.of("לא לצלצל"),
                Optional.of("דנה לוי"),
                Optional.of("052-345-6789"),
                Optional.of("3"),
                Optional.of("12"),
                Optional.of("1234#"));

        PlacedOrder placed = placeOrder().place(dispatcher, full);

        Order stored = orders.get(placed.order()).orElseThrow();
        assertThat(stored.window())
                .isEqualTo(TimeWindow.on(DeliveryDate.of(TOMORROW), LocalTime.of(10, 0), LocalTime.of(12, 30)));
        assertThat(stored.weight()).isEqualTo(Weight.kilograms(new BigDecimal("3.25")));
        assertThat(stored.volume()).isEqualTo(Volume.litres(new BigDecimal("7")));
        assertThat(stored.serviceTime()).isEqualTo(ServiceTime.ofSeconds(240));
        assertThat(stored.priority()).isEqualTo(Priority.of(1));
        assertThat(stored.leaveAtDoor()).isFalse();
        assertThat(stored.reference()).isEqualTo(ExternalReference.of(REFERENCE));
        assertThat(stored.note()).isEqualTo(DriverNote.of("לא לצלצל"));
        assertThat(stored.recipient())
                .isEqualTo(new Recipient(
                        Optional.of(ContactName.of("דנה לוי")), Optional.of(PhoneNumber.parse("052-345-6789"))));
        assertThat(stored.access()).isEqualTo(AccessDetails.of("3", "12", "1234#"));
    }

    @Test
    void GivenADateWith200Orders_WhenOneMoreIsPlaced_ThenDateFull() {
        Customer customer = held(aCustomer().build());
        orders.withCapacity(dateWith(TOMORROW, DateCapacity.LIMIT));
        DateFull refusal = new DateFull(DeliveryDate.of(TOMORROW), DateCapacity.LIMIT);

        assertRefused(() -> placeOrder().place(dispatcher, bare(customer.id(), TOMORROW)), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenADateWith199Orders_WhenOneMoreIsPlaced_ThenThe200thIsPlaced() {
        Customer customer = held(aCustomer().build());
        orders.withCapacity(dateWith(TOMORROW, DateCapacity.LIMIT - 1));

        placeOrder().place(dispatcher, bare(customer.id(), TOMORROW));

        assertThat(orders.added()).hasSize(1);
    }

    @Test
    void GivenAReferenceUsedOnTheDate_WhenPlacedWithIt_ThenDuplicateOrderReference() {
        Customer customer = held(aCustomer().build());
        orders.withCapacity(DateCapacity.readUnderLock(
                DeliveryDate.of(TOMORROW),
                List.of(new DateCapacity.DatedOrder(OrderId.of(new UUID(0, 1)), ExternalReference.of(REFERENCE)))));
        DuplicateOrderReference refusal = new DuplicateOrderReference(DeliveryDate.of(TOMORROW));

        assertRefused(() -> placeOrder().place(dispatcher, withReference(customer.id(), TOMORROW)), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenAReferenceUsedOnAnotherDate_WhenPlacedWithIt_ThenItIsPlaced() {
        Customer customer = held(aCustomer().build());
        LocalDate otherDate = TOMORROW.plusDays(1);
        orders.withCapacity(DateCapacity.readUnderLock(
                DeliveryDate.of(otherDate),
                List.of(new DateCapacity.DatedOrder(OrderId.of(new UUID(0, 1)), ExternalReference.of(REFERENCE)))));

        PlacedOrder placed = placeOrder().place(dispatcher, withReference(customer.id(), TOMORROW));

        assertThat(orders.get(placed.order()).orElseThrow().reference()).isEqualTo(ExternalReference.of(REFERENCE));
    }

    @Test
    void GivenYesterday_WhenPlaced_ThenDateInPast() {
        Customer customer = held(aCustomer().build());
        LocalDate yesterday = TODAY.minusDays(1);
        DateInPast refusal = new DateInPast(DeliveryDate.of(yesterday));

        assertRefused(() -> placeOrder().place(dispatcher, bare(customer.id(), yesterday)), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenNoCustomerWithTheId_WhenPlaced_ThenNotFound() {
        CustomerId unknown = CustomerId.of(UUID.fromString("0190a5e2-0000-7000-8000-00000000c0ff"));

        assertThatThrownBy(() -> placeOrder().place(dispatcher, bare(unknown, TOMORROW)))
                .isInstanceOfSatisfying(NotFound.class, refusal -> {
                    assertThat(refusal.kind()).isEqualTo("Customer");
                    assertThat(refusal.id()).isEqualTo(unknown.value());
                });

        assertThat(orders.locked()).isEmpty();
        assertRecorded(AuditOutcome.refused(ErrorCode.of(NotFound.CODE)), NamedRecord.of(unknown));
    }

    @Test
    void GivenARetiredCustomer_WhenPlaced_ThenCustomerRetired() {
        Customer retired = held(aCustomer().retiredAt(RETIRED).build());
        CustomerRetired refusal = new CustomerRetired(retired.id());

        assertRefused(() -> placeOrder().place(dispatcher, bare(retired.id(), TOMORROW)), refusal);

        assertThat(orders.locked()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(retired.id()));
    }

    @Test
    void GivenAnInvalidRecipientPhone_WhenPlaced_ThenInvalidPhoneNumber() {
        Customer customer = held(aCustomer().build());
        Command bare = bare(customer.id(), TOMORROW);
        Command badPhone = new Command(
                customer.id(),
                TOMORROW,
                bare.window(),
                bare.weightKilograms(),
                bare.volumeLitres(),
                bare.serviceTimeMinutes(),
                bare.priority(),
                bare.reference(),
                bare.note(),
                Optional.of("דנה לוי"),
                Optional.of("not-a-phone"),
                bare.floor(),
                bare.apartment(),
                bare.entranceCode());

        assertRefused(() -> placeOrder().place(dispatcher, badPhone), new InvalidPhoneNumber());

        assertThat(orders.locked()).isEmpty();
        assertRecorded(AuditOutcome.refused(new InvalidPhoneNumber()), NamedRecord.of(customer.id()));
    }

    private void assertRecorded(AuditOutcome outcome, NamedRecord named) {
        AuditRecord record = appended.only();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).containsExactly(named);
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
