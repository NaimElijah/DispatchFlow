package com.dispatchflow.orders.application.service.importbatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.ErrorCode;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryImportBatchRepository;
import com.dispatchflow.orders.application.port.out.InMemoryOrderRepository;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport.ImportOutcome;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DateInPast;
import com.dispatchflow.orders.domain.OrdersError.DateTooFarAhead;
import com.dispatchflow.orders.domain.OrdersError.EncodingNotConfirmed;
import com.dispatchflow.orders.domain.OrdersError.FieldMissing;
import com.dispatchflow.orders.domain.OrdersError.ImportDiscarded;
import com.dispatchflow.orders.domain.OrdersError.ImportExpired;
import com.dispatchflow.orders.domain.OrdersError.NothingToImport;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.RejectedRow;
import com.dispatchflow.orders.domain.RowErrors;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.RuleViolations;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.SettableClock;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Confirming and discarding an import against in-memory fakes of Orders' ports and the real audit
 * log (FR-204, FR-399, FR-413, ADR-086, ADR-172): each valid row imports, each other row is listed
 * by number with its reasons, the context is read again with its dates locked in ascending order,
 * each new customer gets one geocoding request, and every refusal but a stale version's leaves its
 * own record.
 */
class ConfirmOrderImportTest {

    private static final LocalDate TODAY = SettableClock.startDay();
    private static final DeliveryDate TOMORROW = DeliveryDate.of(TODAY.plusDays(1));
    private static final DeliveryDate NEXT_WEEK = DeliveryDate.of(TODAY.plusDays(7));
    private static final long ID_PREFIX = 0x0190a5e200007100L;

    private static final FileHash HASH =
            new FileHash("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08");
    private static final Address FIRST_ADDRESS = Address.of("הנביאים 10, ירושלים");
    private static final Address SECOND_ADDRESS = Address.of("יפו 20, ירושלים");
    private static final Address KNOWN_ADDRESS = Address.of("שד' בן גוריון 1, חיפה");
    private static final ContactName NAME = ContactName.of("רות ישראלי");
    private static final PhoneNumber PHONE = PhoneNumber.parse("052-345-6780");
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
    private final InMemoryGeocodeRequests geocodeRequests = new InMemoryGeocodeRequests();
    private final Company company = () -> FACTS;
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final AuditLogService auditLog = new AuditLogService(appended);
    private final SettableClock clock = new SettableClock();
    private final SequentialIds ids = new SequentialIds(ID_PREFIX);

    private ConfirmOrderImport confirmOrderImport() {
        return new ConfirmOrderImport(
                new ConfirmOrderImportChange(
                        imports, customers, orders, geocodeRequests, company, ids, clock, auditLog),
                auditLog,
                clock);
    }

    private DiscardOrderImport discardOrderImport() {
        return new DiscardOrderImport(new DiscardOrderImportChange(imports, clock, auditLog), auditLog, clock);
    }

    @Test
    void GivenAFileWithOneBadRow_WhenConfirmed_ThenTheGoodRowsImportAndTheBadRowIsListed() {
        ImportBatch batch = previewAndGet(
                cleanRow(2, FIRST_ADDRESS, TOMORROW), unreadableRow(3), cleanRow(4, FIRST_ADDRESS, TOMORROW));

        ImportOutcome outcome = confirm(batch);

        assertThat(outcome.orders()).hasSize(2);
        assertThat(orders.added()).extracting(Order::id).containsExactlyElementsOf(outcome.orders());
        assertThat(outcome.newCustomers()).hasSize(1);
        assertThat(customers.find(outcome.newCustomers().getFirst())).isPresent();
        assertThat(outcome.rejected())
                .containsExactly(new RejectedRow(
                        RowNumber.of(3), new RowErrors(List.of(new FieldMissing(ImportColumn.ADDRESS)))));
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Confirmed.class);
        assertThat(batch.rejectedRows()).isEqualTo(outcome.rejected());
        assertThat(imports.saveCount()).isEqualTo(1);
    }

    @Test
    void GivenAConfirmation_WhenStored_ThenOneSucceededRecordNamesTheBatch() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));

        confirm(batch);

        AuditRecord record = appended.records().getLast();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.at()).isEqualTo(clock.now());
        assertThat(record.records()).containsExactly(NamedRecord.of(batch.id()));
    }

    @Test
    void GivenRowsOnTwoDatesInDescendingOrder_WhenConfirmed_ThenTheDatesAreLockedInAscendingOrder() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, NEXT_WEEK), cleanRow(3, FIRST_ADDRESS, TOMORROW));
        int lockedByThePreview = orders.lockedDates().size();

        confirm(batch);

        assertThat(orders.lockedDates()
                        .subList(lockedByThePreview, orders.lockedDates().size()))
                .containsExactly(TOMORROW, NEXT_WEEK);
    }

    @Test
    void GivenAnImportCreatingTwoCustomers_WhenConfirmed_ThenEachGetsOneRequest() {
        ImportBatch batch = previewAndGet(
                cleanRow(2, FIRST_ADDRESS, TOMORROW),
                cleanRow(3, SECOND_ADDRESS, TOMORROW),
                cleanRow(4, FIRST_ADDRESS, TOMORROW));

        ImportOutcome outcome = confirm(batch);

        assertThat(outcome.newCustomers()).hasSize(2);
        assertThat(geocodeRequests.waiting())
                .extracting(request -> request.customer())
                .containsExactlyInAnyOrderElementsOf(outcome.newCustomers());
        assertThat(geocodeRequests.waiting())
                .extracting(request -> request.address())
                .containsExactlyInAnyOrder(NormalizedAddress.of(FIRST_ADDRESS), NormalizedAddress.of(SECOND_ADDRESS));
    }

    @Test
    void GivenAnImportRowMatchingACustomer_WhenConfirmed_ThenNoRequestIsWritten() {
        CustomerMatch.Candidate known =
                new CustomerMatch.Candidate(CustomerId.of(new UUID(0, 1)), NAME, PHONE, CUSTOMER_DEFAULTS);
        customers.withCandidatesAt(NormalizedAddress.of(KNOWN_ADDRESS), known);
        ImportBatch batch = previewAndGet(cleanRow(2, KNOWN_ADDRESS, TOMORROW));

        ImportOutcome outcome = confirm(batch);

        assertThat(outcome.newCustomers()).isEmpty();
        assertThat(orders.added()).extracting(Order::customer).containsExactly(known.id());
        assertThat(geocodeRequests.waiting()).isEmpty();
    }

    @Test
    void GivenADateFilledAfterThePreview_WhenConfirmed_ThenTheRowThatNoLongerFitsIsListedWithDateFull() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW), cleanRow(3, FIRST_ADDRESS, NEXT_WEEK));
        orders.withCapacity(dateWithOrders(TOMORROW, DateCapacity.LIMIT));

        ImportOutcome outcome = confirm(batch);

        assertThat(outcome.orders()).hasSize(1);
        assertThat(outcome.rejected())
                .containsExactly(new RejectedRow(
                        RowNumber.of(2), new RowErrors(List.of(new DateFull(TOMORROW, DateCapacity.LIMIT)))));
    }

    @Test
    void GivenARowDatedMoreThanAYearAhead_WhenConfirmed_ThenItIsListedWithDateTooFarAhead() {
        DeliveryDate aYearAhead = DeliveryDate.of(TODAY.plusYears(1));
        DeliveryDate aDayLater = DeliveryDate.of(TODAY.plusYears(1).plusDays(1));
        ImportBatch batch =
                previewAndGet(cleanRow(2, FIRST_ADDRESS, aYearAhead), cleanRow(3, FIRST_ADDRESS, aDayLater));

        ImportOutcome outcome = confirm(batch);

        assertThat(outcome.orders()).hasSize(1);
        assertThat(outcome.rejected())
                .containsExactly(new RejectedRow(
                        RowNumber.of(3), new RowErrors(List.of(new DateTooFarAhead(aDayLater, aYearAhead)))));
    }

    @Test
    void GivenAFileWhoseEveryRowIsBad_WhenConfirmed_ThenNothingToImportIsRecordedAndNothingIsStored() {
        ImportBatch batch = previewAndGet(unreadableRow(2), unreadableRow(3));

        assertThatThrownBy(() -> confirm(batch))
                .isInstanceOfSatisfying(
                        RuleViolations.class,
                        refused -> assertThat(refused.summary()).isEqualTo(new NothingToImport(2)));

        assertThat(orders.added()).isEmpty();
        assertThat(imports.saveCount()).isZero();
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Previewed.class);
        assertThat(appended.records().getLast().outcome())
                .isEqualTo(AuditOutcome.refused(ErrorCode.of(new NothingToImport(2))));
        assertThat(appended.records().getLast().records()).containsExactly(NamedRecord.of(batch.id()));
    }

    @Test
    void GivenAPreviewMadeOverAnHourAgo_WhenConfirmed_ThenImportExpired() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME);

        assertThatThrownBy(() -> confirm(batch))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isEqualTo(new ImportExpired()));

        assertThat(orders.added()).isEmpty();
        assertThat(appended.records().getLast().outcome())
                .isEqualTo(AuditOutcome.refused(ErrorCode.of(new ImportExpired())));
    }

    @Test
    void GivenAStaleVersion_WhenConfirmed_ThenStaleVersionAndNothingIsStored() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        Version stale = batch.version().next();

        assertThatThrownBy(() -> confirmOrderImport().confirm(dispatcher, batch.id(), false, stale))
                .isInstanceOf(StaleVersion.class);

        assertThat(orders.added()).isEmpty();
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Previewed.class);
    }

    @Test
    void GivenNoImportWithTheId_WhenConfirmed_ThenNotFound() {
        ImportBatchId unknown = ImportBatchId.of(new UUID(ID_PREFIX, 999));

        assertThatThrownBy(() -> confirmOrderImport().confirm(dispatcher, unknown, false, Version.of(0)))
                .isInstanceOf(NotFound.class);
    }

    @Test
    void GivenAPreview_WhenDiscarded_ThenItKeepsNoRowAndOneSucceededRecordNamesIt() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));

        discardOrderImport().discard(dispatcher, batch.id(), batch.version());

        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Discarded.class);
        assertThat(batch.rows()).isEmpty();
        assertThat(imports.saveCount()).isEqualTo(1);
        AuditRecord record = appended.records().getLast();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(record.records()).containsExactly(NamedRecord.of(batch.id()));
    }

    @Test
    void GivenADiscardedPreview_WhenDiscardedAgain_ThenImportDiscardedIsRecorded() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        discardOrderImport().discard(dispatcher, batch.id(), batch.version());

        assertThatThrownBy(() -> discardOrderImport().discard(dispatcher, batch.id(), batch.version()))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isEqualTo(new ImportDiscarded()));

        assertThat(appended.records().getLast().outcome())
                .isEqualTo(AuditOutcome.refused(ErrorCode.of(new ImportDiscarded())));
    }

    @Test
    void GivenADiscardedPreview_WhenConfirmed_ThenImportDiscardedAndNothingIsImported() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        discardOrderImport().discard(dispatcher, batch.id(), batch.version());

        assertThatThrownBy(() -> confirm(batch))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isEqualTo(new ImportDiscarded()));

        assertThat(orders.added()).isEmpty();
    }

    @Test
    void GivenAStaleVersion_WhenDiscarded_ThenStaleVersionAndThePreviewStays() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));

        assertThatThrownBy(() -> discardOrderImport()
                        .discard(dispatcher, batch.id(), batch.version().next()))
                .isInstanceOf(StaleVersion.class);

        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Previewed.class);
    }

    @Test
    void GivenAConfirmedImport_WhenConfirmedAgainWithItsPreviewsVersion_ThenStaleVersionAndNoOrderIsAdded() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        Version previewed = batch.version();
        confirm(batch);
        int added = orders.added().size();

        assertThatThrownBy(() -> confirmOrderImport().confirm(dispatcher, batch.id(), false, previewed))
                .isInstanceOf(StaleVersion.class);

        assertThat(orders.added()).hasSize(added);
        assertThat(imports.confirmationLockCount()).isEqualTo(2);
    }

    @Test
    void GivenAWindows1255Preview_WhenConfirmedWithoutAcceptingTheEncoding_ThenEncodingNotConfirmed() {
        ImportBatch batch = previewAndGet(FileEncoding.WINDOWS_1255, cleanRow(2, FIRST_ADDRESS, TOMORROW));

        assertThatThrownBy(() -> confirmOrderImport().confirm(dispatcher, batch.id(), false, batch.version()))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.error()).isEqualTo(new EncodingNotConfirmed()));

        assertThat(orders.added()).isEmpty();
    }

    @Test
    void GivenAWindows1255Preview_WhenConfirmedAcceptingTheEncoding_ThenItsRowsImport() {
        ImportBatch batch = previewAndGet(FileEncoding.WINDOWS_1255, cleanRow(2, FIRST_ADDRESS, TOMORROW));

        ImportOutcome outcome = confirmOrderImport().confirm(dispatcher, batch.id(), true, batch.version());

        assertThat(outcome.orders()).hasSize(1);
    }

    /** At 23:30 in Israel a row for today is fine; at 00:10, still the same day in UTC, it is past. */
    @Test
    void GivenARowForTodayPreviewedBeforeMidnight_WhenConfirmedAfterMidnightInIsrael_ThenItIsListedWithDateInPast() {
        clock.advanceBy(Duration.ofHours(13).plusMinutes(30));
        ImportBatch batch = previewAndGet(
                cleanRow(2, FIRST_ADDRESS, DeliveryDate.of(TODAY)), cleanRow(3, SECOND_ADDRESS, TOMORROW));
        clock.advanceBy(Duration.ofMinutes(40));

        ImportOutcome outcome = confirm(batch);

        assertThat(clock.now().atZone(ZoneOffset.UTC).toLocalDate()).isEqualTo(TODAY);
        assertThat(outcome.orders()).hasSize(1);
        assertThat(outcome.rejected())
                .containsExactly(new RejectedRow(
                        RowNumber.of(2), new RowErrors(List.of(new DateInPast(DeliveryDate.of(TODAY))))));
    }

    @Test
    void GivenAConfirmationAfterThePreview_WhenStored_ThenTheImportAndItsRequestsCarryTheConfirmationsTime() {
        ImportBatch batch = previewAndGet(cleanRow(2, FIRST_ADDRESS, TOMORROW));
        clock.advanceBy(Duration.ofMinutes(20));

        confirm(batch);

        assertThat(batch.state()).isEqualTo(new ImportBatch.State.Confirmed(clock.now()));
        assertThat(geocodeRequests.waiting())
                .singleElement()
                .satisfies(request -> assertThat(request.requestedAt()).isEqualTo(clock.now()));
    }

    @Test
    void GivenNoImportWithTheId_WhenDiscarded_ThenNotFoundIsRecordedNamingIt() {
        ImportBatchId unknown = ImportBatchId.of(new UUID(ID_PREFIX, 998));

        assertThatThrownBy(() -> discardOrderImport().discard(dispatcher, unknown, Version.of(0)))
                .isInstanceOf(NotFound.class);

        AuditRecord record = appended.records().getLast();
        assertThat(record.outcome()).isEqualTo(AuditOutcome.refused(ErrorCode.of(NotFound.CODE)));
        assertThat(record.records()).containsExactly(NamedRecord.of(unknown));
    }

    private ImportOutcome confirm(ImportBatch batch) {
        return confirmOrderImport().confirm(dispatcher, batch.id(), false, batch.version());
    }

    private ImportBatch previewAndGet(ImportRow... rows) {
        return previewAndGet(FileEncoding.UTF_8, rows);
    }

    private ImportBatch previewAndGet(FileEncoding encoding, ImportRow... rows) {
        ImportBatchId id = new PreviewOrderImport(imports, customers, orders, company, ids, clock, auditLog)
                .preview(dispatcher, HASH, encoding, List.of(rows));
        return imports.find(id).orElseThrow();
    }

    private static ImportRow unreadableRow(int number) {
        return new ImportRow.Unreadable(RowNumber.of(number), List.of(new FieldMissing(ImportColumn.ADDRESS)));
    }

    private static ImportRow cleanRow(int number, Address address, DeliveryDate date) {
        OrderDetails details = new OrderDetails(
                Optional.empty(),
                Weight.kilograms(BigDecimal.ONE),
                Volume.litres(BigDecimal.ONE),
                Optional.empty(),
                Priority.byDefault(),
                false,
                Optional.empty(),
                Recipient.NONE,
                Optional.empty(),
                AccessDetails.NONE);
        return new ImportRow.Parsed(
                RowNumber.of(number), new ImportLine(address, Optional.of(NAME), Optional.of(PHONE), date, details));
    }

    private static DateCapacity dateWithOrders(DeliveryDate date, int count) {
        return DateCapacity.readUnderLock(
                date,
                IntStream.rangeClosed(1, count)
                        .mapToObj(n ->
                                new DateCapacity.DatedOrder(OrderId.of(new UUID(ID_PREFIX + 1, n)), Optional.empty()))
                        .toList());
    }
}
