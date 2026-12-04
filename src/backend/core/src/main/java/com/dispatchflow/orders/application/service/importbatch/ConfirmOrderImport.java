package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyNotSetUp;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.GeocodeRequests;
import com.dispatchflow.orders.application.port.out.ImportBatchRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.RejectedRow;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.RuleViolations;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.IdGenerator;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * A dispatcher confirms an import preview within its hour (FR-204, FR-399, ADR-086, ADR-172): the
 * use case reads the {@code ImportContext} again, because customers, references and capacity may
 * have changed since the preview, and calls {@code ImportBatch.confirm}. Every row is checked again:
 * each valid row imports, and each other row is left out and listed by its number with its reasons
 * (FR-204, FR-412), which the confirmed batch keeps (FR-414); a confirmation with no valid row is
 * refused (FR-413). In one transaction it saves the batch, adds every new customer and order the
 * confirmation returns (DL §6.1 point 1), and, once geocoding is built, writes a geocoding request
 * for each new customer (FR-12, FR-311). A Windows-1255 file needs the dispatcher's confirmation of
 * the decoded preview (FR-313).
 *
 * <p>Like every changing call it writes its audit record, a refused attempt's in its own
 * transaction (NFR-23, ADR-110).
 *
 * <p>To Be Implemented.
 */
@Transactional
public class ConfirmOrderImport {

    private final ImportBatchRepository imports;
    private final CustomerRepository customers;
    private final OrderRepository orders;
    private final GeocodeRequests geocodeRequests;
    private final Company company;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog auditLog;

    /**
     * Creates the use case.
     *
     * @param imports where imports are kept
     * @param customers where customers are kept, for each address's candidates and the new ones
     * @param orders where orders are kept, for each date's capacity and the new ones
     * @param geocodeRequests the geocoding outbox, for the new customers
     * @param company Access's company profile, for a new customer's defaults
     * @param ids the source of the new customers' and orders' IDs
     * @param clock today and the time of the confirmation
     * @param auditLog the audit trail
     */
    public ConfirmOrderImport(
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
     * Confirms the import.
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param batch the import
     * @param encodingConfirmed whether the dispatcher confirmed the decoded preview (FR-313)
     * @param expected the version of the preview the dispatcher confirmed (BR-76)
     * @return the orders and the customers the import created, and each rejected row's number and
     *     reasons
     * @throws NotFound when no import has the ID
     * @throws CompanyNotSetUp when no Admin has set the company profile up yet
     * @throws RuleViolation with {@code ImportAlreadyConfirmed}, {@code ImportDiscarded} or {@code
     *     ImportExpired}, then with {@code EncodingNotConfirmed} (FR-313), then with {@code
     *     NothingToImport} for an import with no row (FR-413)
     * @throws RuleViolations with the summary {@code NothingToImport} and a {@code RowRefused} for
     *     each error of each row, in row order, when no row is valid; nothing is imported and the
     *     preview stays as it was (FR-203, FR-413)
     * @throws StaleVersion when the import changed since {@code expected}
     */
    public ImportOutcome confirm(Actor actor, ImportBatchId batch, boolean encodingConfirmed, Version expected) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * What a confirmed import created, by ID only, and what it left out, by row number and reasons,
     * so it holds no personal value: IDs, dates and codes only (FR-204, ADR-172).
     *
     * <p>To Be Implemented.
     *
     * @param orders the new orders, one per row that imported, in row order
     * @param newCustomers the customers the import created, in the order of their first rows that
     *     imported (FR-311)
     * @param rejected each rejected row's number and reasons, in row order (FR-204, FR-414)
     */
    public record ImportOutcome(List<OrderId> orders, List<CustomerId> newCustomers, List<RejectedRow> rejected) {

        /** Copies the lists. */
        public ImportOutcome {
            orders = List.copyOf(orders);
            newCustomers = List.copyOf(newCustomers);
            rejected = List.copyOf(rejected);
        }
    }
}
