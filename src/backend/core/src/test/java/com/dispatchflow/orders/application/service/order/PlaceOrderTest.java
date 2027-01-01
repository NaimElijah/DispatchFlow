package com.dispatchflow.orders.application.service.order;

import static com.dispatchflow.orders.domain.CustomerBuilder.aCustomer;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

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
import com.dispatchflow.orders.domain.OrdersError.BlankContactName;
import com.dispatchflow.orders.domain.OrdersError.CustomerRetired;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Placing an order through the form (FR-09, FR-211, BR-49, BR-53, BR-101, BR-113, BR-116, BR-124,
 * BR-141), against in-memory customers and orders and the real audit log over an in-memory store:
 * the change places the order on the date's capacity, read under its lock, stores it and records
 * its success, and the use case records each refusal, naming the customer, once the change has
 * refused (ADR-110, ADR-149, ADR-150).
 *
 * <p>The clock reads 01:30 on 15 June in Israel, which is still 14 June in UTC, so a use case that
 * worked out today in UTC would take 14 June for today (BR-116, BR-141, ADR-088).
 */
class PlaceOrderTest {

    private static final Instant NOW = Instant.parse("2027-06-14T22:30:00.123456Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final LocalDate TOMORROW = TODAY.plusDays(1);
    private static final Instant RETIRED = Instant.parse("2026-01-01T08:00:00Z");
    private static final long ID_PREFIX = 0x0190a5e2_0000_7202L;
    private static final OrderId FIRST_ORDER = OrderId.of(SequentialIds.nth(ID_PREFIX, 1));
    private static final CustomerId UNKNOWN = CustomerId.of(UUID.fromString("0190a5e2-0000-7000-8000-00000000c0ff"));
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

    private Customer keepInRepository(Customer customer) {
        customers.addSaved(customer);
        return customer;
    }

    private Order placeAndGet(Form form) {
        PlacedOrder placed = placeOrder().place(dispatcher, form.command());
        return orders.find(placed.order()).orElseThrow();
    }

    private static DateCapacity dateWithOrders(LocalDate date, int count) {
        return DateCapacity.readUnderLock(
                DeliveryDate.of(date),
                IntStream.rangeClosed(1, count)
                        .mapToObj(n -> new DateCapacity.DatedOrder(OrderId.of(new UUID(0, n)), Optional.empty()))
                        .toList());
    }

    private static DateCapacity dateWithReference(LocalDate date) {
        return DateCapacity.readUnderLock(
                DeliveryDate.of(date),
                List.of(new DateCapacity.DatedOrder(OrderId.of(new UUID(0, 1)), ExternalReference.of(REFERENCE))));
    }

    // --- what the order takes

    @Test
    void GivenAnOrderWithNoWindow_WhenPlaced_ThenItTakesTheCustomersDefaultWindow() {
        Customer customer = keepInRepository(aCustomer().build());

        Order stored = placeAndGet(Form.bare(customer.id()));

        assertThat(stored.window()).isEqualTo(customer.orderDefaults().window().on(DeliveryDate.of(TOMORROW)));
    }

    @Test
    void GivenABareForm_WhenPlaced_ThenItTakesTheDefaultServiceTimeAndPriorityAndNoTextOrRecipient() {
        Customer customer = keepInRepository(aCustomer().build());

        Order stored = placeAndGet(Form.bare(customer.id()));

        assertThat(stored.serviceTime())
                .isEqualTo(customer.orderDefaults().serviceTime().orElseThrow());
        assertThat(stored.priority()).isEqualTo(Priority.byDefault());
        assertThat(stored.leaveAtDoor()).isFalse();
        assertThat(stored.reference()).isEmpty();
        assertThat(stored.note()).isEmpty();
        assertThat(stored.recipient()).isEqualTo(Recipient.NONE);
        assertThat(stored.access()).isEqualTo(AccessDetails.NONE);
    }

    @Test
    void GivenAValidForm_WhenPlaced_ThenTheOrderJoinsItsDateUnderTheLockAndOneSucceededRecordNamesIt() {
        Customer customer = keepInRepository(aCustomer().build());

        PlacedOrder placed =
                placeOrder().place(dispatcher, Form.bare(customer.id()).command());

        assertThat(placed).isEqualTo(new PlacedOrder(FIRST_ORDER, Version.of(0)));
        Order stored = orders.find(FIRST_ORDER).orElseThrow();
        assertThat(stored.customer()).isEqualTo(customer.id());
        assertThat(stored.date()).isEqualTo(DeliveryDate.of(TOMORROW));
        assertThat(stored.placedAt()).isEqualTo(NOW);
        assertThat(stored.lastChangedAt()).isEqualTo(NOW);
        assertThat(orders.lockedDates()).containsExactly(DeliveryDate.of(TOMORROW));
        assertRecorded(AuditOutcome.succeeded(), NamedRecord.of(FIRST_ORDER));
    }

    @Test
    void GivenEveryFieldOfTheForm_WhenPlaced_ThenTheOrderHoldsThemBuilt() {
        Customer customer = keepInRepository(aCustomer().build());
        Form full = Form.bare(customer.id());
        full.window = Optional.of(new ProposedWindow(LocalTime.of(10, 0), LocalTime.of(12, 30)));
        full.weight = new BigDecimal("3.25");
        full.volume = new BigDecimal("7");
        full.serviceTimeMinutes = Optional.of(4);
        full.priority = Optional.of(1);
        full.reference = Optional.of(REFERENCE);
        full.note = Optional.of("לא לצלצל");
        full.recipientName = Optional.of("דנה לוי");
        full.recipientPhone = Optional.of("052-345-6789");
        full.floor = Optional.of("3");
        full.apartment = Optional.of("12");
        full.entranceCode = Optional.of("1234#");

        Order stored = placeAndGet(full);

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
    void GivenBlankTextsBesideTheRecipient_WhenPlaced_ThenEachReadsAsLeftOut() {
        Customer customer = keepInRepository(aCustomer().build());
        Form blanks = Form.bare(customer.id());
        blanks.reference = Optional.of("  ");
        blanks.note = Optional.of("  ");
        blanks.floor = Optional.of("  ");
        blanks.apartment = Optional.of("  ");
        blanks.entranceCode = Optional.of("  ");

        Order stored = placeAndGet(blanks);

        assertThat(stored.reference()).isEmpty();
        assertThat(stored.note()).isEmpty();
        assertThat(stored.access()).isEqualTo(AccessDetails.NONE);
    }

    // --- the date's rules, under its lock

    @Test
    void GivenADateWith200Orders_WhenOneMoreIsPlaced_ThenDateFull() {
        Customer customer = keepInRepository(aCustomer().build());
        orders.withCapacity(dateWithOrders(TOMORROW, DateCapacity.LIMIT));
        DateFull refusal = new DateFull(DeliveryDate.of(TOMORROW), DateCapacity.LIMIT);

        assertRefused(
                () -> placeOrder().place(dispatcher, Form.bare(customer.id()).command()), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenADateWith199Orders_WhenOneMoreIsPlaced_ThenThe200thIsPlaced() {
        Customer customer = keepInRepository(aCustomer().build());
        orders.withCapacity(dateWithOrders(TOMORROW, DateCapacity.LIMIT - 1));

        placeOrder().place(dispatcher, Form.bare(customer.id()).command());

        assertThat(orders.added()).hasSize(1);
    }

    @Test
    void GivenAReferenceUsedOnTheDate_WhenPlacedWithIt_ThenDuplicateOrderReference() {
        Customer customer = keepInRepository(aCustomer().build());
        orders.withCapacity(dateWithReference(TOMORROW));
        DuplicateOrderReference refusal = new DuplicateOrderReference(DeliveryDate.of(TOMORROW));
        Form withReference = Form.bare(customer.id());
        withReference.reference = Optional.of(REFERENCE);

        assertRefused(() -> placeOrder().place(dispatcher, withReference.command()), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenAReferenceUsedOnAnotherDate_WhenPlacedWithIt_ThenItIsPlaced() {
        Customer customer = keepInRepository(aCustomer().build());
        orders.withCapacity(dateWithReference(TOMORROW.plusDays(1)));
        Form withReference = Form.bare(customer.id());
        withReference.reference = Optional.of(REFERENCE);

        Order stored = placeAndGet(withReference);

        assertThat(stored.reference()).isEqualTo(ExternalReference.of(REFERENCE));
    }

    @Test
    void GivenYesterday_WhenPlaced_ThenDateInPast() {
        Customer customer = keepInRepository(aCustomer().build());
        // 14 June: today in UTC at NOW, yesterday in Israel.
        LocalDate yesterday = TODAY.minusDays(1);
        DateInPast refusal = new DateInPast(DeliveryDate.of(yesterday));
        Form pastDate = Form.bare(customer.id());
        pastDate.date = yesterday;

        assertRefused(() -> placeOrder().place(dispatcher, pastDate.command()), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    /** NOW is 14 June in UTC and 15 June in Israel, whose today the year counts from. */
    @Test
    void GivenAYearAfterTodayInIsraelWhileUtcIsStillYesterday_WhenPlaced_ThenItIsPlaced() {
        Customer customer = keepInRepository(aCustomer().build());
        LocalDate aYearAhead = LocalDate.of(2028, 6, 15);
        Form latestDate = Form.bare(customer.id());
        latestDate.date = aYearAhead;

        assertThat(placeAndGet(latestDate).date()).isEqualTo(DeliveryDate.of(aYearAhead));
    }

    @Test
    void GivenADateOverAYearAhead_WhenPlaced_ThenDateTooFarAhead() {
        Customer customer = keepInRepository(aCustomer().build());
        LocalDate tooFar = LocalDate.of(2028, 6, 16);
        DateTooFarAhead refusal =
                new DateTooFarAhead(DeliveryDate.of(tooFar), DeliveryDate.of(LocalDate.of(2028, 6, 15)));
        Form farDate = Form.bare(customer.id());
        farDate.date = tooFar;

        assertRefused(() -> placeOrder().place(dispatcher, farDate.command()), refusal);

        assertThat(orders.added()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(customer.id()));
    }

    @Test
    void GivenTodayInIsraelWhileUtcIsStillYesterday_WhenPlaced_ThenItIsPlacedOnToday() {
        Customer customer = keepInRepository(aCustomer().build());
        Form today = Form.bare(customer.id());
        today.date = TODAY;

        Order stored = placeAndGet(today);

        assertThat(stored.date()).isEqualTo(DeliveryDate.of(TODAY));
    }

    // --- the customer's refusals, which come before the form's

    @Test
    void GivenNoCustomerWithTheId_WhenPlaced_ThenNotFound() {
        assertThatThrownBy(
                        () -> placeOrder().place(dispatcher, Form.bare(UNKNOWN).command()))
                .isInstanceOfSatisfying(NotFound.class, refusal -> {
                    assertThat(refusal.kind()).isEqualTo("Customer");
                    assertThat(refusal.id()).isEqualTo(UNKNOWN.value());
                });

        assertThat(orders.lockedDates()).isEmpty();
        assertRecorded(AuditOutcome.refused(ErrorCode.of(NotFound.CODE)), NamedRecord.of(UNKNOWN));
    }

    @Test
    void GivenAnUnknownCustomerAndAnInvalidPhone_WhenPlaced_ThenNotFound() {
        Form badPhone = Form.bare(UNKNOWN);
        badPhone.recipientPhone = Optional.of("not-a-phone");

        assertThatThrownBy(() -> placeOrder().place(dispatcher, badPhone.command()))
                .isInstanceOf(NotFound.class);

        assertRecorded(AuditOutcome.refused(ErrorCode.of(NotFound.CODE)), NamedRecord.of(UNKNOWN));
    }

    @Test
    void GivenARetiredCustomer_WhenPlaced_ThenCustomerRetired() {
        Customer retired = keepInRepository(aCustomer().retiredAt(RETIRED).build());
        CustomerRetired refusal = new CustomerRetired(retired.id());

        assertRefused(
                () -> placeOrder().place(dispatcher, Form.bare(retired.id()).command()), refusal);

        assertThat(orders.lockedDates()).isEmpty();
        assertRecorded(AuditOutcome.refused(refusal), NamedRecord.of(retired.id()));
    }

    @Test
    void GivenARetiredCustomerAndAnInvalidPhone_WhenPlaced_ThenCustomerRetired() {
        Customer retired = keepInRepository(aCustomer().retiredAt(RETIRED).build());
        Form badPhone = Form.bare(retired.id());
        badPhone.recipientPhone = Optional.of("not-a-phone");

        assertRefused(() -> placeOrder().place(dispatcher, badPhone.command()), new CustomerRetired(retired.id()));
    }

    // --- the form's refusals, which come before the date's lock

    @Test
    void GivenAnInvalidRecipientPhone_WhenPlaced_ThenInvalidPhoneNumber() {
        Customer customer = keepInRepository(aCustomer().build());
        Form badPhone = Form.bare(customer.id());
        badPhone.recipientName = Optional.of("דנה לוי");
        badPhone.recipientPhone = Optional.of("not-a-phone");

        assertRefused(() -> placeOrder().place(dispatcher, badPhone.command()), new InvalidPhoneNumber());

        assertThat(orders.lockedDates()).isEmpty();
        assertRecorded(AuditOutcome.refused(new InvalidPhoneNumber()), NamedRecord.of(customer.id()));
    }

    /** One refusal answers a form with several, so it is the first in the form's order. */
    @Test
    void GivenEveryTextAndPhoneRefused_WhenCorrectedOneByOne_ThenEachRefusalNamesTheFirstStillRefused() {
        Form form = Form.bare(keepInRepository(aCustomer().build()).id());
        Optional<String> refused = Optional.of("a\u202Eb");
        form.reference = refused;
        form.note = refused;
        form.recipientName = refused;
        form.recipientPhone = refused;
        form.floor = refused;
        form.apartment = refused;
        form.entranceCode = refused;
        List<Runnable> corrections = List.of(
                () -> form.reference = Optional.empty(),
                () -> form.note = Optional.empty(),
                () -> form.recipientName = Optional.empty(),
                () -> form.recipientPhone = Optional.empty(),
                () -> form.floor = Optional.empty(),
                () -> form.apartment = Optional.empty(),
                () -> form.entranceCode = Optional.empty());

        List<String> named = new ArrayList<>();
        for (Runnable correction : corrections) {
            named.add(fieldRefusedIn(form));
            correction.run();
        }

        assertThat(named)
                .containsExactly(
                        "reference", "note", "recipientName", "recipientPhone", "floor", "apartment", "entranceCode");
    }

    private String fieldRefusedIn(Form form) {
        RuleViolation refusal =
                catchThrowableOfType(RuleViolation.class, () -> placeOrder().place(dispatcher, form.command()));
        return refusal.field().orElseThrow();
    }

    @Test
    void GivenABlankRecipientName_WhenPlaced_ThenBlankContactName() {
        Customer customer = keepInRepository(aCustomer().build());
        Form blankName = Form.bare(customer.id());
        blankName.recipientName = Optional.of("  ");

        assertRefused(() -> placeOrder().place(dispatcher, blankName.command()), new BlankContactName());

        assertThat(orders.added()).isEmpty();
    }

    @Test
    void GivenABlankRecipientPhone_WhenPlaced_ThenInvalidPhoneNumber() {
        Customer customer = keepInRepository(aCustomer().build());
        Form blankPhone = Form.bare(customer.id());
        blankPhone.recipientPhone = Optional.of("  ");

        assertRefused(() -> placeOrder().place(dispatcher, blankPhone.command()), new InvalidPhoneNumber());

        assertThat(orders.added()).isEmpty();
    }

    private void assertRecorded(AuditOutcome outcome, NamedRecord named) {
        AuditRecord record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).containsExactly(named);
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }

    /**
     * The order form as a test fills it in, field by field, before it becomes a {@link Command}. It
     * starts bare, for tomorrow: no window, service time, priority or text, so the defaults apply.
     */
    private static final class Form {

        private final CustomerId customer;
        private LocalDate date = TOMORROW;
        private Optional<ProposedWindow> window = Optional.empty();
        private BigDecimal weight = new BigDecimal("12.5");
        private BigDecimal volume = new BigDecimal("40");
        private Optional<Integer> serviceTimeMinutes = Optional.empty();
        private Optional<Integer> priority = Optional.empty();
        private Optional<String> reference = Optional.empty();
        private Optional<String> note = Optional.empty();
        private Optional<String> recipientName = Optional.empty();
        private Optional<String> recipientPhone = Optional.empty();
        private Optional<String> floor = Optional.empty();
        private Optional<String> apartment = Optional.empty();
        private Optional<String> entranceCode = Optional.empty();

        private Form(CustomerId customer) {
            this.customer = customer;
        }

        static Form bare(CustomerId customer) {
            return new Form(customer);
        }

        Command command() {
            return new Command(
                    customer,
                    date,
                    window,
                    weight,
                    volume,
                    serviceTimeMinutes,
                    priority,
                    reference,
                    note,
                    recipientName,
                    recipientPhone,
                    floor,
                    apartment,
                    entranceCode);
        }
    }
}
