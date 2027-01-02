package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport.ImportOutcome;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.orders.domain.ImportContext;
import com.dispatchflow.orders.domain.ImportResult;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.Order;
import com.dispatchflow.orders.domain.PreviewRow;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.RuleViolations;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * The transaction of {@link ConfirmOrderImport}: it first takes the confirmations' lock, so a second
 * confirmation of the same import, or of another at the same new address, waits for this one and then
 * reads what it stored, a moved version or the customer it created, instead of importing twice. Then
 * it loads the import, checks its version, reads the context again — each address's candidates, and
 * each date's capacity under the date's lock, in ascending date order as the preview reads them, so
 * a confirmation and a preview that share dates can't deadlock (ADR-162 decision 6) — confirms
 * the batch, saves it, adds every new customer and order, writes a geocoding request for each new
 * customer, and writes the audit record of its success, all in one transaction (DL §6.1 point 1,
 * TS §6.2, ADR-060, ADR-129, ADR-149). The batch is saved before the adds, whose flush would
 * otherwise write it outside {@code VersionedSave}'s check.
 */
@Transactional
public class ConfirmOrderImportChange {

    private static final String IMPORT_KIND = ImportBatch.class.getSimpleName();

    /** A row needs at most two new IDs: its new customer's and its order's. */
    private static final int IDS_PER_ROW = 2;

    private final ImportBatchRepository imports;
    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final GeocodeRequests geocodeRequests;
    private final Company company;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the transaction.
     *
     * @param imports where imports are kept
     * @param customers where customers are kept, for each address's candidates and the new ones
     * @param orders where orders are kept, for each date's capacity and the new ones
     * @param geocodeRequests the geocoding outbox, for the new customers (FR-12, FR-311)
     * @param company Access's company profile, for a new customer's defaults
     * @param ids the source of the new customers' and orders' IDs
     * @param clock today and the time of the confirmation
     * @param auditLog the audit trail, written in the change's transaction (TS §6.2)
     */
    public ConfirmOrderImportChange(
            ImportBatchRepository imports,
            CustomerRepository customers,
            OrderRepository orders,
            GeocodeRequests geocodeRequests,
            Company company,
            IdGenerator ids,
            Clock clock,
            AuditLog auditLog) {
        this.imports = imports;
        this.customers = customers;
        this.orders = orders;
        this.geocodeRequests = geocodeRequests;
        this.company = company;
        this.ids = ids;
        this.clock = clock;
        this.auditLog = auditLog;
    }

    /**
     * Confirms the import and records the success.
     *
     * @param actor the dispatcher
     * @param id the import
     * @param encodingConfirmed whether the dispatcher confirmed the decoded preview (FR-313)
     * @param expected the version of the preview the dispatcher confirmed (BR-76)
     * @return the orders and customers the import created, and each rejected row's number and
     *     reasons
     * @throws NotFound when no import has the ID
     * @throws StaleVersion when the import changed since {@code expected}, or since it was loaded
     * @throws RuleViolation as {@link ImportBatch#confirm} throws it
     * @throws RuleViolations with the summary {@code NothingToImport} when no row is valid
     */
    public ImportOutcome apply(Actor actor, ImportBatchId id, boolean encodingConfirmed, Version expected) {
        imports.lockConfirmations();
        ImportBatch batch = imports.find(id).orElseThrow(() -> new NotFound(IMPORT_KIND, id.value()));
        StaleVersion.requireCurrent(IMPORT_KIND, id.value(), batch.version(), expected);
        List<ImportRow> rows = batch.rows().stream().map(PreviewRow::row).toList();
        ImportContext context = ImportContextBuilder.from(rows, customers, orders, company);
        Instant now = clock.now();
        ImportResult result =
                batch.confirm(context, encodingConfirmed, ids.nextIds(IDS_PER_ROW * rows.size()), clock.today(), now);
        imports.save(batch);
        customers.addAll(result.customers());
        for (Customer customer : result.customers()) {
            geocodeRequests.add(customer.id(), customer.normalizedAddress().orElseThrow(), now);
        }
        orders.addAll(result.orders());
        // The import alone: up to 2,000 new records would pass ADR-114's cap of 500 (ADR-218).
        auditLog.recordSuccess(actor.callContext(), now, List.of(AuditedRecord.of(batch.id())));
        return new ImportOutcome(
                result.orders().stream().map(Order::id).toList(),
                result.customers().stream().map(Customer::id).toList(),
                result.rejected());
    }
}
