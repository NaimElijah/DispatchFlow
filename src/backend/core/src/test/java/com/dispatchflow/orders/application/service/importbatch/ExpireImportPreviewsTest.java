package com.dispatchflow.orders.application.service.importbatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryImportBatchRepository;
import com.dispatchflow.orders.application.port.out.InMemoryOrderRepository;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.importbatch.PreviewsNotExpired.Failure;
import com.dispatchflow.orders.domain.AccessDetails;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ContactName;
import com.dispatchflow.orders.domain.FileEncoding;
import com.dispatchflow.orders.domain.FileHash;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.OrderDetails;
import com.dispatchflow.orders.domain.OrdersError.ImportNotYetExpired;
import com.dispatchflow.orders.domain.Recipient;
import com.dispatchflow.orders.domain.RowNumber;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.Priority;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.dispatchflow.shared.application.SequentialIds;
import com.dispatchflow.shared.application.SettableClock;
import com.dispatchflow.shared.application.StaleVersion;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The hourly sweep of import previews against in-memory fakes of Orders' ports, the real audit log
 * and a clock the test moves (FR-399, NFR-31, ADR-086, ADR-066): a preview past its hour is expired
 * with no row left and one record, one within it is kept, one that ended or changed since it was
 * listed is skipped, and a second run finds nothing more. A preview that fails in another way, such
 * as one listed too soon or one that can't load, fails the run, which names it, after the rest are
 * expired.
 */
class ExpireImportPreviewsTest {

    private static final long ID_PREFIX = 0x0190a5e200007200L;
    private static final DeliveryDate TOMORROW =
            DeliveryDate.of(SettableClock.startDay().plusDays(1));
    private static final FileHash HASH =
            new FileHash("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08");
    private static final ContactName NAME = ContactName.of("רות ישראלי");
    private static final PhoneNumber PHONE = PhoneNumber.parse("052-345-6780");
    private static final CompanyFacts FACTS = new CompanyFacts(
            "DispatchFlow",
            CompanyLanguage.HEBREW,
            LocalTime.of(9, 0),
            LocalTime.of(17, 0),
            Optional.of(Duration.ofMinutes(5)));
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final CallContext CALL = CallContext.serverStep("expireImportPreviews", TRACE_ID);

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryImportBatchRepository stored = new InMemoryImportBatchRepository();
    private final ListedThen imports = new ListedThen(stored);
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final InMemoryOrderRepository orders = new InMemoryOrderRepository();
    private final Company company = () -> FACTS;
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private final AuditLogService auditLog = new AuditLogService(appended);
    private final SettableClock clock = new SettableClock();
    private final SequentialIds ids = new SequentialIds(ID_PREFIX);

    private final ExpireImportPreviews sweep =
            new ExpireImportPreviews(new ExpireImportPreviewsChange(imports, clock, auditLog));

    @Test
    void GivenAPreview59MinutesOld_WhenTheSweepRuns_ThenItIsKept() {
        ImportBatch batch = previewAndGet("הנביאים 10, ירושלים");
        clock.advanceBy(Duration.ofMinutes(59));

        int expired = sweep.expireDue(CALL);

        assertThat(expired).isZero();
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Previewed.class);
        assertThat(batch.rows()).hasSize(1);
        assertThat(stored.saveCount()).isZero();
    }

    @Test
    void GivenAPreviewExactlyAnHourOld_WhenTheSweepRuns_ThenItWaitsForTheNextRun() {
        ImportBatch batch = previewAndGet("הנביאים 10, ירושלים");
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME);

        int expired = sweep.expireDue(CALL);

        assertThat(expired).isZero();
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Previewed.class);
        assertThat(stored.saveCount()).isZero();
    }

    @Test
    void GivenAPreview61MinutesOld_WhenTheSweepRuns_ThenItIsExpiredWithNoRows() {
        ImportBatch batch = previewAndGet("הנביאים 10, ירושלים");
        int recordsOfThePreview = appended.records().size();
        clock.advanceBy(Duration.ofMinutes(61));

        int expired = sweep.expireDue(CALL);

        assertThat(expired).isEqualTo(1);
        assertThat(batch.state()).isInstanceOf(ImportBatch.State.Expired.class);
        assertThat(batch.rows()).isEmpty();
        assertThat(stored.saveCount()).isEqualTo(1);
        List<AuditRecord> sweepRecords = appended.records()
                .subList(recordsOfThePreview, appended.records().size());
        assertThat(sweepRecords).singleElement().satisfies(record -> {
            assertThat(record.outcome()).isEqualTo(AuditOutcome.succeeded());
            assertThat(record.operation()).isEqualTo(new OperationName("expireImportPreviews"));
            assertThat(record.at()).isEqualTo(clock.now());
            assertThat(record.records()).containsExactly(NamedRecord.of(batch.id()));
        });
    }

    @Test
    void GivenAPreviewConfirmedAfterItWasListed_WhenTheSweepReachesIt_ThenItIsSkippedAndTheRestExpire() {
        ImportBatch confirmed = previewAndGet("הנביאים 10, ירושלים");
        ImportBatch left = previewAndGet("יפו 20, ירושלים");
        // The confirmation read its clock within the preview's hour, and commits after the sweep listed it.
        SettableClock confirmationClock = new SettableClock();
        confirmationClock.advanceBy(Duration.ofMinutes(59));
        imports.runAfterListing(() -> confirmOrderImportUseCaseWith(confirmationClock)
                .confirm(dispatcher, confirmed.id(), false, confirmed.version()));
        clock.advanceBy(Duration.ofMinutes(61));

        int expired = sweep.expireDue(CALL);

        assertThat(expired).isEqualTo(1);
        assertThat(confirmed.state()).isInstanceOf(ImportBatch.State.Confirmed.class);
        assertThat(left.state()).isInstanceOf(ImportBatch.State.Expired.class);
        assertThat(left.rows()).isEmpty();
    }

    @Test
    void GivenTheSweepRanOnce_WhenItRunsAgain_ThenItExpiresNothingMore() {
        previewAndGet("הנביאים 10, ירושלים");
        previewAndGet("יפו 20, ירושלים");
        clock.advanceBy(Duration.ofMinutes(61));
        assertThat(sweep.expireDue(CALL)).isEqualTo(2);
        int records = appended.records().size();

        int again = sweep.expireDue(CALL);

        assertThat(again).isZero();
        assertThat(stored.saveCount()).isEqualTo(2);
        assertThat(appended.records()).hasSize(records);
    }

    @Test
    void
            GivenPreviewsThatFailForDifferentReasons_WhenTheSweepRuns_ThenTheRestExpireAndTheRunFailsNamingEachWithItsCause() {
        ImportBatch damaged = previewAndGet("הנביאים 10, ירושלים");
        ImportBatch broken = previewAndGet("הנביאים 12, ירושלים");
        ImportBatch left = previewAndGet("יפו 20, ירושלים");
        StoredStateInvalid unreadable = new StoredStateInvalid(ImportBatch.class, "a stored value is refused");
        AssertionError bug = new AssertionError("a command left a state that breaks a rule");
        imports.failToLoad(damaged.id(), unreadable);
        imports.failToLoad(broken.id(), bug);
        clock.advanceBy(Duration.ofMinutes(61));

        assertThatThrownBy(() -> sweep.expireDue(CALL)).isInstanceOfSatisfying(PreviewsNotExpired.class, failed -> {
            assertThat(failed.expiredCount()).isEqualTo(1);
            assertThat(failed.failures())
                    .containsExactly(new Failure(damaged.id(), unreadable), new Failure(broken.id(), bug));
        });
        assertThat(left.state()).isInstanceOf(ImportBatch.State.Expired.class);
        assertThat(damaged.state()).isInstanceOf(ImportBatch.State.Previewed.class);
    }

    @Test
    void GivenAPreviewChangedBetweenItsLoadAndItsSave_WhenTheSweepRuns_ThenItIsSkippedAndTheRestExpire() {
        ImportBatch changed = previewAndGet("הנביאים 10, ירושלים");
        ImportBatch left = previewAndGet("יפו 20, ירושלים");
        imports.changeBeforeItsSave(changed.id());
        clock.advanceBy(Duration.ofMinutes(61));

        int expired = sweep.expireDue(CALL);

        assertThat(expired).isEqualTo(1);
        assertThat(left.state()).isInstanceOf(ImportBatch.State.Expired.class);
    }

    @Test
    void GivenAPreviewListedBeforeItsHourPassed_WhenTheSweepRuns_ThenTheRestExpireAndTheRunFailsNamingIt() {
        ImportBatch due = previewAndGet("יפו 20, ירושלים");
        clock.advanceBy(Duration.ofMinutes(61));
        ImportBatch young = previewAndGet("הנביאים 10, ירושלים");
        imports.alsoList(young.id());

        assertThatThrownBy(() -> sweep.expireDue(CALL)).isInstanceOfSatisfying(PreviewsNotExpired.class, failed -> {
            assertThat(failed.expiredCount()).isEqualTo(1);
            assertThat(failed.failures()).singleElement().satisfies(failure -> {
                assertThat(failure.batch()).isEqualTo(young.id());
                assertThat(failure.cause())
                        .isInstanceOfSatisfying(
                                RuleViolation.class,
                                refused -> assertThat(refused.error()).isInstanceOf(ImportNotYetExpired.class));
            });
        });
        assertThat(due.state()).isInstanceOf(ImportBatch.State.Expired.class);
        assertThat(young.state()).isInstanceOf(ImportBatch.State.Previewed.class);
    }

    /** Previews one clean row at a new address for tomorrow, at the clock's time. */
    private ImportBatch previewAndGet(String address) {
        ImportRow row = new ImportRow.Parsed(
                RowNumber.of(2),
                new ImportLine(Address.of(address), Optional.of(NAME), Optional.of(PHONE), TOMORROW, details()));
        ImportBatchId id = new PreviewOrderImport(imports, customers, orders, company, ids, clock, auditLog)
                .preview(dispatcher, HASH, FileEncoding.UTF_8, List.of(row));
        return stored.find(id).orElseThrow();
    }

    private ConfirmOrderImport confirmOrderImportUseCaseWith(SettableClock at) {
        return new ConfirmOrderImport(
                new ConfirmOrderImportChange(
                        imports, customers, orders, new InMemoryGeocodeRequests(), company, ids, at, auditLog),
                auditLog,
                at);
    }

    private static OrderDetails details() {
        return new OrderDetails(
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
    }

    /**
     * The imports, which can run a step just after the sweep lists them, as a confirmation that
     * commits then would, can list one its cutoff leaves out, as a wrong listing would, can fail an
     * import's load, as a stored error naming a moved record would
     * (ADR-127 decision 7), and can refuse one's save as stale, as a change since its load would.
     */
    private static final class ListedThen implements ImportBatchRepository {

        private final ImportBatchRepository imports;
        private Runnable afterListing = () -> {};
        private final List<ImportBatchId> listedToo = new ArrayList<>();
        private final Map<ImportBatchId, Throwable> unloadable = new HashMap<>();
        private Optional<ImportBatchId> changed = Optional.empty();

        ListedThen(ImportBatchRepository imports) {
            this.imports = imports;
        }

        void alsoList(ImportBatchId id) {
            listedToo.add(id);
        }

        void runAfterListing(Runnable step) {
            afterListing = step;
        }

        void failToLoad(ImportBatchId id, Throwable failure) {
            unloadable.put(id, failure);
        }

        void changeBeforeItsSave(ImportBatchId id) {
            changed = Optional.of(id);
        }

        @Override
        public List<ImportBatchId> listPreviewsOlderThan(Instant cutoff) {
            List<ImportBatchId> listed = new ArrayList<>(imports.listPreviewsOlderThan(cutoff));
            listed.addAll(listedToo);
            afterListing.run();
            afterListing = () -> {};
            return listed;
        }

        @Override
        public Optional<ImportBatch> find(ImportBatchId id) {
            switch (unloadable.get(id)) {
                case RuntimeException failure -> throw failure;
                case Error failure -> throw failure;
                case null, default -> {
                    return imports.find(id);
                }
            }
        }

        @Override
        public void lockConfirmations() {
            imports.lockConfirmations();
        }

        @Override
        public void add(ImportBatch batch) {
            imports.add(batch);
        }

        @Override
        public void save(ImportBatch batch) {
            if (changed.equals(Optional.of(batch.id()))) {
                throw new StaleVersion("ImportBatch", batch.id().value());
            }
            imports.save(batch);
        }
    }
}
