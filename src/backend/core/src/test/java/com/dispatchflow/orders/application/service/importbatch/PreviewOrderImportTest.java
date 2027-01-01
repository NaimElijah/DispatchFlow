package com.dispatchflow.orders.application.service.importbatch;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryImportBatchRepository;
import com.dispatchflow.orders.application.port.out.InMemoryOrderRepository;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.ExternalReference;
import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.AmbiguousAddress;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.OrdersError.FieldMissing;
import com.dispatchflow.orders.domain.OrdersError.NewCustomerNeedsNameAndPhone;
import com.dispatchflow.orders.domain.PreviewRow;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.SequentialIds;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Previewing an import against in-memory fakes of Orders' ports and the real audit log (ADR-086):
 * the use case reads each address's candidates and each date's capacity, keeps every row's errors,
 * and stores the preview, which is never refused. The dates are locked in ascending order (ADR-162
 * decision 6).
 */
class PreviewOrderImportTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final DeliveryDate TOMORROW = DeliveryDate.of(TODAY.plusDays(1));
    private static final DeliveryDate NEXT_WEEK = DeliveryDate.of(TODAY.plusDays(7));
    private static final Instant NOW = Instant.parse("2027-06-15T06:00:00Z");
    private static final long ID_PREFIX = 0x0190a5e200007000L;

    private static final FileHash HASH =
            new FileHash("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08");
    private static final Address NEW_ADDRESS = Address.of("הנביאים 10, ירושלים");
    private static final Address SHARED_ADDRESS = Address.of("שד' בן גוריון 1, חיפה");
    private static final ContactName NAME = ContactName.of("רות ישראלי");
    private static final PhoneNumber PHONE = PhoneNumber.parse("052-345-6780");
    private static final ExternalReference REFERENCE =
            ExternalReference.of("SHOP-1").orElseThrow();
    private static final OrderDefaults CUSTOMER_DEFAULTS = new OrderDefaults(
            DailyWindow.of(LocalTime.of(8, 0), LocalTime.of(20, 0)), Optional.of(ServiceTime.ofSeconds(600)));
    private static final CompanyFacts FACTS = new CompanyFacts(
            "DispatchFlow",
            CompanyLanguage.HEBREW,
            LocalTime.of(9, 0),
            LocalTime.of(17, 0),
            Optional.of(Duration.ofMinutes(5)));

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryImportBatchRepository imports = new InMemoryImportBatchRepository();
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
    private final Company company = () -> FACTS;
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private PreviewOrderImport previewOrderImport() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        return new PreviewOrderImport(
                imports,
                customers,
                orders,
                company,
                new SequentialIds(ID_PREFIX),
                clock,
                new AuditLogService(appended));
    }

    @Test
    void GivenARowMatchingNoCustomerWithoutAPhone_WhenPreviewed_ThenItCarriesNewCustomerNeedsNameAndPhone() {
        ImportBatch batch = previewAndGet(
                row(2, NEW_ADDRESS, TOMORROW, Optional.of(NAME), Optional.empty(), Optional.empty(), false));

        assertThat(batch.rows().get(0).errors()).containsExactly(new NewCustomerNeedsNameAndPhone());
    }

    @Test
    void GivenARowMatchingTwoCustomers_WhenPreviewed_ThenItCarriesAmbiguousAddress() {
        CustomerMatch.Candidate first = candidate(1);
        CustomerMatch.Candidate second = candidate(2);
        customers.withCandidatesAt(NormalizedAddress.of(SHARED_ADDRESS), first, second);

        ImportBatch batch = previewAndGet(cleanRow(2, SHARED_ADDRESS, TOMORROW));

        assertThat(batch.rows().get(0).errors())
                .containsExactly(new AmbiguousAddress(List.of(first.id(), second.id())));
    }

    @Test
    void GivenTwoRowsWithOneReferenceOnADate_WhenPreviewed_ThenTheLaterRowAloneCarriesDuplicateOrderReference() {
        ImportBatch batch = previewAndGet(
                row(2, NEW_ADDRESS, TOMORROW, Optional.of(NAME), Optional.of(PHONE), Optional.of(REFERENCE), false),
                row(3, NEW_ADDRESS, TOMORROW, Optional.of(NAME), Optional.of(PHONE), Optional.of(REFERENCE), false));

        assertThat(batch.rows().get(0).errors()).doesNotContain(new DuplicateOrderReference(TOMORROW));
        assertThat(batch.rows().get(1).errors()).containsExactly(new DuplicateOrderReference(TOMORROW));
    }

    @Test
    void GivenADateWith199OrdersAndTwoRows_WhenPreviewed_ThenTheSecondRowAloneCarriesDateFull() {
        orders.withCapacity(dateWithOrders(TOMORROW, DateCapacity.LIMIT - 1));

        ImportBatch batch = previewAndGet(cleanRow(2, NEW_ADDRESS, TOMORROW), cleanRow(3, NEW_ADDRESS, TOMORROW));

        assertThat(batch.rows().get(0).errors()).doesNotContain(new DateFull(TOMORROW, DateCapacity.LIMIT));
        assertThat(batch.rows().get(1).errors()).containsExactly(new DateFull(TOMORROW, DateCapacity.LIMIT));
    }

    @Test
    void GivenAFileWithErrors_WhenPreviewed_ThenTheBatchIsStillAdded() {
        ImportBatch batch = previewAndGet(
                new ImportRow.Unreadable(RowNumber.of(2), List.of(new FieldMissing(ImportColumn.ADDRESS))));

        assertThat(imports.all()).containsExactly(batch);
        assertThat(batch.rows().get(0).errors()).containsExactly(new FieldMissing(ImportColumn.ADDRESS));
    }

    @Test
    void GivenAPreview_WhenStored_ThenOneSucceededRecordNamesTheBatchAtNow() {
        ImportBatch batch = previewAndGet(cleanRow(2, NEW_ADDRESS, TOMORROW));

        AuditRecord record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.records()).containsExactly(NamedRecord.of(batch.id()));
    }

    @Test
    void GivenARowDatedYesterday_WhenPreviewed_ThenItCarriesDateInPastAndThePreviewTimeIsNow() {
        DeliveryDate yesterday = DeliveryDate.of(TODAY.minusDays(1));

        ImportBatch batch = previewAndGet(cleanRow(2, NEW_ADDRESS, yesterday));

        assertThat(batch.rows().get(0).errors()).contains(new DateInPast(yesterday));
        assertThat(batch.previewedAt()).isEqualTo(NOW);
    }

    @Test
    void GivenARowDatedTooFarAhead_WhenPreviewed_ThenTheRowIsRejected() {
        DeliveryDate aYearAhead = DeliveryDate.of(LocalDate.of(2028, 6, 15));
        DeliveryDate aDayLater = DeliveryDate.of(LocalDate.of(2028, 6, 16));

        ImportBatch batch = previewAndGet(cleanRow(2, NEW_ADDRESS, aYearAhead), cleanRow(3, NEW_ADDRESS, aDayLater));

        assertThat(batch.rows().get(0).errors()).isEmpty();
        assertThat(batch.rows().get(1).errors()).containsExactly(new DateTooFarAhead(aDayLater, aYearAhead));
    }

    @Test
    void GivenARowWithDoorYes_WhenPreviewed_ThenItIsParsedAndKeepsTheFlag() {
        ImportBatch batch = previewAndGet(
                row(2, NEW_ADDRESS, TOMORROW, Optional.of(NAME), Optional.of(PHONE), Optional.empty(), true));

        PreviewRow previewed = batch.rows().get(0);
        assertThat(previewed.errors()).isEmpty();
        assertThat(previewed.row())
                .isInstanceOfSatisfying(
                        ImportRow.Parsed.class,
                        parsed ->
                                assertThat(parsed.line().order().leaveAtDoor()).isTrue());
    }

    @Test
    void GivenRowsOnTwoDatesInDescendingOrder_WhenPreviewed_ThenTheDatesAreLockedInAscendingOrder() {
        previewAndGet(cleanRow(2, NEW_ADDRESS, NEXT_WEEK), cleanRow(3, NEW_ADDRESS, TOMORROW));

        assertThat(orders.lockedDates()).containsExactly(TOMORROW, NEXT_WEEK);
    }

    private ImportBatch previewAndGet(ImportRow... rows) {
        ImportBatchId id = previewOrderImport().preview(dispatcher, HASH, FileEncoding.UTF_8, List.of(rows));
        return imports.find(id).orElseThrow();
    }

    private static ImportRow cleanRow(int number, Address address, DeliveryDate date) {
        return row(number, address, date, Optional.of(NAME), Optional.of(PHONE), Optional.empty(), false);
    }

    private static ImportRow row(
            int number,
            Address address,
            DeliveryDate date,
            Optional<ContactName> name,
            Optional<PhoneNumber> phone,
            Optional<ExternalReference> reference,
            boolean leaveAtDoor) {
        OrderDetails details = new OrderDetails(
                Optional.empty(),
                Weight.kilograms(BigDecimal.ONE),
                Volume.litres(BigDecimal.ONE),
                Optional.empty(),
                Priority.byDefault(),
                leaveAtDoor,
                reference,
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
        return new ImportRow.Parsed(RowNumber.of(number), new ImportLine(address, name, phone, date, details));
    }

    private static CustomerMatch.Candidate candidate(int number) {
        return new CustomerMatch.Candidate(CustomerId.of(new UUID(0, number)), NAME, PHONE, CUSTOMER_DEFAULTS);
    }

    private static DateCapacity dateWithOrders(DeliveryDate date, int count) {
        return DateCapacity.readUnderLock(
                date,
                IntStream.rangeClosed(1, count)
                        .mapToObj(
                                n -> new DateCapacity.DatedOrder(OrderId.of(new UUID(ID_PREFIX, n)), Optional.empty()))
                        .toList());
    }
}
