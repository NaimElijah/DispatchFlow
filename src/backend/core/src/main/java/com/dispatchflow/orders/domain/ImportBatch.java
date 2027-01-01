package com.dispatchflow.orders.domain;

import com.dispatchflow.orders.domain.OrdersError.AmbiguousAddress;
import com.dispatchflow.orders.domain.OrdersError.DateFull;
import com.dispatchflow.orders.domain.OrdersError.DuplicateOrderReference;
import com.dispatchflow.orders.domain.OrdersError.EncodingNotConfirmed;
import com.dispatchflow.orders.domain.OrdersError.ImportAlreadyConfirmed;
import com.dispatchflow.orders.domain.OrdersError.ImportDiscarded;
import com.dispatchflow.orders.domain.OrdersError.ImportExpired;
import com.dispatchflow.orders.domain.OrdersError.ImportNotYetExpired;
import com.dispatchflow.orders.domain.OrdersError.NewCustomerNeedsNameAndPhone;
import com.dispatchflow.orders.domain.OrdersError.NothingToImport;
import com.dispatchflow.orders.domain.OrdersError.RowRefused;
import com.dispatchflow.shared.AggregateRoot;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.FreshIds;
import com.dispatchflow.shared.ImportBatchId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.RuleViolations;
import com.dispatchflow.shared.StoredLists;
import com.dispatchflow.shared.StoredStateInvalid;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One uploaded order file, previewed and then confirmed (DL §4.3, §9.4, ADR-086, ADR-172). It owns
 * the rules of an import:
 *
 * <ul>
 *   <li>every row is checked and every rejected row reported with its reasons (FR-203);
 *   <li>confirming imports every row valid at that moment and lists every other row as rejected, by
 *       its number with its reasons (FR-204, FR-412), and is refused when no row is valid (FR-413);
 *   <li>a file read as Windows-1255 is confirmed only when the dispatcher confirms its encoding
 *       (FR-313);
 *   <li>a preview is confirmed once, within the hour after it was made (FR-399).
 * </ul>
 *
 * <p>Once confirmed, discarded or expired, a batch keeps none of its rows, which hold personal data
 * (NFR-31, ADR-086). A confirmed one keeps each rejected row's number and reasons, which hold none
 * (FR-414, FR-417).
 *
 * <p>A row the file reader could not read is checked no further: its errors are the reader's. A
 * row read whole is checked by the rules of a new order, and every rule it breaks is kept, where
 * {@link Order#place} stops at the first. It is also checked against the other rows and the stored
 * records: the address names one customer or creates one (FR-310 to FR-312), a reference is unique
 * on its date within the file and among the date's orders (FR-211), and a date's orders, existing
 * and imported, stay within the limit (BR-101, BR-113). Only a row that will import takes a place
 * in its date's limit or claims its reference, in row order (BR-137).
 *
 * <p>Its rows hold names, phones, addresses and entrance codes, which are personal data.
 *
 * <p>It is mapped for JPA (ADR-126): its key is its ID's UUID, its {@link State} a kind and the
 * time the state was reached, its rows an ordered element collection of {@link StoredPreviewRow}s
 * (ADR-127 decision 3), which a confirmed, discarded or expired batch empties, so its save deletes
 * them, and its rejected rows an ordered element collection of {@link StoredRejectedRow}s, filled
 * once at confirmation and never changed. Every command checks all its rules before it changes
 * anything, and every change ends by checking the invariants at rest.
 */
@Entity
@Table(schema = "orders", name = "import_batch")
public class ImportBatch extends AggregateRoot implements PersonalData {

    /** How long a preview may wait for confirmation (FR-399, ADR-086). */
    public static final Duration PREVIEW_LIFETIME = Duration.ofHours(1);

    /** Where the batch is in its lifecycle (DL §9.4). */
    public sealed interface State {

        /** Uploaded and checked, waiting for the dispatcher. */
        record Previewed() implements State {}

        /**
         * Confirmed: its customers and orders were created.
         *
         * @param at when it was confirmed
         */
        record Confirmed(Instant at) implements State {

            /** Checks the time is given. */
            public Confirmed {
                Objects.requireNonNull(at, "at");
            }
        }

        /**
         * Discarded by the dispatcher; its rows are gone (FR-399).
         *
         * @param at when it was discarded
         */
        record Discarded(Instant at) implements State {

            /** Checks the time is given. */
            public Discarded {
                Objects.requireNonNull(at, "at");
            }
        }

        /**
         * Not confirmed within its hour; its rows are gone (FR-399).
         *
         * @param at when the sweep expired it
         */
        record Expired(Instant at) implements State {

            /** Checks the time is given. */
            public Expired {
                Objects.requireNonNull(at, "at");
            }
        }

        /**
         * Rebuilds a stored state from its columns (ADR-178 decision 3), so a renamed state fails
         * here, not as a read that silently finds nothing. Only the module's domain and its
         * persistence adapter call it.
         *
         * @param kind the stored {@code state} column: {@code PREVIEWED}, {@code CONFIRMED}, {@code
         *     DISCARDED} or {@code EXPIRED}
         * @param since the stored {@code state_since}: null while previewed, the time the state
         *     began for any other
         * @return the state
         * @throws StoredStateInvalid when the kind is unknown, or {@code since} is present for a
         *     preview or missing for any other state
         */
        static State ofStored(String kind, @Nullable Instant since) {
            StateKind parsed;
            try {
                parsed = StateKind.valueOf(kind);
            } catch (IllegalArgumentException unknown) {
                throw new StoredStateInvalid(ImportBatch.class, "unknown import state: " + kind);
            }
            return switch (parsed) {
                case PREVIEWED -> {
                    if (since != null) {
                        throw new StoredStateInvalid(ImportBatch.class, "a preview has no state_since");
                    }
                    yield new Previewed();
                }
                case CONFIRMED -> new Confirmed(requireStateStartTime(since));
                case DISCARDED -> new Discarded(requireStateStartTime(since));
                case EXPIRED -> new Expired(requireStateStartTime(since));
            };
        }

        private static Instant requireStateStartTime(@Nullable Instant since) {
            if (since == null) {
                throw new StoredStateInvalid(ImportBatch.class, "a batch no longer previewed has its state_since");
            }
            return since;
        }
    }

    /** Which {@link State} a batch is in. */
    private enum StateKind {
        PREVIEWED,
        CONFIRMED,
        DISCARDED,
        EXPIRED
    }

    @Id
    private UUID id;

    private FileHash hash;

    @Enumerated(EnumType.STRING)
    private FileEncoding encoding;

    // Row order, which the preview shows and the invariants check.
    @ElementCollection
    @CollectionTable(schema = "orders", name = "import_row", joinColumns = @JoinColumn(name = "import_batch_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredPreviewRow> rows = new ArrayList<>();

    // Row order, which the confirmed import shows and the invariants check (FR-414).
    @ElementCollection
    @CollectionTable(
            schema = "orders",
            name = "import_rejected_row",
            joinColumns = @JoinColumn(name = "import_batch_id"))
    @OrderColumn(name = "position", nullable = false)
    private List<StoredRejectedRow> rejected = new ArrayList<>();

    private Instant previewedAt;

    @Enumerated(EnumType.STRING)
    private StateKind state;

    /** When a confirmed, discarded or expired batch reached its state; null while previewed. */
    private @Nullable Instant stateSince;

    /** For Hibernate, which sets the fields from the stored rows and then runs {@link #checkStored}. */
    protected ImportBatch() {}

    private ImportBatch(
            ImportBatchId id, FileHash hash, FileEncoding encoding, List<PreviewRow> previewed, Instant previewedAt) {
        this.id = id.value();
        this.hash = hash;
        this.encoding = encoding;
        previewed.forEach(row -> rows.add(new StoredPreviewRow(row)));
        this.previewedAt = previewedAt;
        this.state = StateKind.PREVIEWED;
    }

    /**
     * Previews an uploaded file: every row is checked, and every error is kept with its row to be
     * shown (FR-203, ADR-086). A preview is never refused: its rejected rows are left out at
     * confirmation, and a confirmation with no valid row is refused (FR-204, FR-413).
     *
     * @param id the new batch's ID
     * @param hash the file's hash
     * @param encoding how the reader decoded it
     * @param rows every row the reader parsed
     * @param context the matches, date capacities and company defaults the rows are checked against
     * @param today today in {@code Asia/Jerusalem}
     * @param now the time of the preview, from which its hour counts
     * @return the batch, previewed, never saved, with its rows in row order
     * @throws java.util.NoSuchElementException when the context lacks a row's address or date, a
     *     programming error
     * @throws StoredStateInvalid when two rows share a number: the reader numbers rows, so this is a
     *     reader bug, refused here so a stored batch never fails {@link #checkStored}
     */
    public static ImportBatch preview(
            ImportBatchId id,
            FileHash hash,
            FileEncoding encoding,
            List<ImportRow> rows,
            ImportContext context,
            LocalDate today,
            Instant now) {
        List<ImportRow> ordered =
                rows.stream().sorted(Comparator.comparing(ImportRow::number)).toList();
        if (ordered.stream().map(ImportRow::number).distinct().count() != ordered.size()) {
            throw new StoredStateInvalid(ImportBatch.class, "two rows share a number");
        }
        List<List<DomainError>> errors = checkRows(ordered, context, today);
        List<PreviewRow> previewed = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            previewed.add(new PreviewRow(ordered.get(i), errors.get(i)));
        }
        ImportBatch batch = new ImportBatch(id, hash, encoding, previewed, now);
        batch.requireInvariants();
        return batch;
    }

    /**
     * Checks the batch as Hibernate loaded it against the invariants at rest (ADR-126 decision 8):
     * a confirmed, discarded or expired batch keeps no row, only a confirmed one keeps rejected
     * rows, the row numbers and the rejected rows' numbers are each unique and ascending, its state
     * is not older than its preview, and it was confirmed within its hour.
     *
     * @throws StoredStateInvalid when a stored list has a gap in its positions, the stored state
     *     breaks one of them, or a stored row can't become a {@link PreviewRow} or a {@link
     *     RejectedRow}
     */
    @PostLoad
    void checkStored() {
        brokenRule().ifPresent(broken -> {
            throw new StoredStateInvalid(ImportBatch.class, broken);
        });
    }

    /** The first invariant at rest the batch breaks, if any: those {@link #checkStored} names. */
    private Optional<String> brokenRule() {
        if (StoredLists.anyHasGap(rows, rejected)) {
            return Optional.of(StoredLists.GAP);
        }
        List<PreviewRow> previewRows = rows();
        if (state != StateKind.PREVIEWED && !previewRows.isEmpty()) {
            return Optional.of("a confirmed, discarded or expired import keeps a row");
        }
        if (!isAscending(previewRows.stream()
                .map(previewRow -> previewRow.row().number())
                .toList())) {
            return Optional.of("the row numbers are not unique and ascending");
        }
        List<RejectedRow> rejectedRows = rejectedRows();
        if (state != StateKind.CONFIRMED && !rejectedRows.isEmpty()) {
            return Optional.of("only a confirmed import keeps rejected rows");
        }
        if (!isAscending(rejectedRows.stream().map(RejectedRow::rowNumber).toList())) {
            return Optional.of("the rejected rows' numbers are not unique and ascending");
        }
        if (stateSince != null && stateSince.isBefore(previewedAt)) {
            return Optional.of("the import's state is older than its preview");
        }
        if (state == StateKind.CONFIRMED
                && stateSince != null
                && !stateSince.isBefore(previewedAt.plus(PREVIEW_LIFETIME))) {
            return Optional.of("the import was confirmed after its hour");
        }
        return Optional.empty();
    }

    private static boolean isAscending(List<RowNumber> numbers) {
        for (int i = 1; i < numbers.size(); i++) {
            if (numbers.get(i).compareTo(numbers.get(i - 1)) <= 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks the state a command left against every invariant at rest (ADR-126 decision 11). Every
     * rule a caller can break was checked before the command changed anything, so a broken
     * invariant here is a bug in the command, not a refusal, and the error rolls its transaction
     * back.
     */
    private void requireInvariants() {
        brokenRule().ifPresent(broken -> {
            throw new AssertionError("an import batch command left a state that breaks: " + broken);
        });
    }

    /**
     * Confirms the import (ADR-086, ADR-172). Every row is checked again against the current facts:
     * each row valid at this moment imports, and each other row is rejected, with every reason,
     * including a row that was clean at the preview and fails now (FR-204). The new customers and
     * orders are returned for the use case to save with the batch (DL §6.1). The batch then keeps
     * no rows, since the orders and customers hold what the dispatcher imported, but keeps each
     * rejected row's number and reasons, without its contents (FR-414, FR-417).
     *
     * <p>The new IDs are drawn in row order, over the rows that import: for each, first its new
     * customer's, when the row creates one, then its order's. Rows whose addresses normalize alike
     * share one new customer, made from the first of them that imports (ADR-102). When a row gives
     * no recipient, and its name or phone differs from those of the customer it matches or shares,
     * its name and phone become its order's recipient. A row that gives a recipient keeps it, and
     * an empty part of it takes the row's name or phone where that differs from the customer's
     * (ADR-115).
     *
     * @param context the matches, date capacities and company defaults, read again
     * @param encodingConfirmed whether the dispatcher confirmed the decoded preview (FR-313)
     * @param ids new IDs: only the rows that import draw from it, one for each new customer and one
     *     for each order, so two for each row are always enough
     * @param today today in {@code Asia/Jerusalem}
     * @param now the time of the confirmation; a time before the preview, from a clock that stepped
     *     back, is recorded as the preview's, so its state is never older than its preview (ADR-115)
     * @return the new customers and orders, and each rejected row's number and reasons in row order
     * @throws RuleViolation with {@link ImportAlreadyConfirmed}, {@link ImportDiscarded} or {@link
     *     ImportExpired}, for a batch no longer previewed or past its hour, then with {@link
     *     EncodingNotConfirmed}, then with a {@link NothingToImport} that counts 0 rows for a batch
     *     with no row
     * @throws RuleViolations with the summary {@link NothingToImport} and a {@link RowRefused} for
     *     each error of each row, in row order, when no row is valid; the batch stays previewed,
     *     unchanged (FR-203, FR-413)
     * @throws java.util.NoSuchElementException when the context lacks a row's address or date, or
     *     {@code ids} runs out: programming errors
     */
    public ImportResult confirm(
            ImportContext context, boolean encodingConfirmed, FreshIds ids, LocalDate today, Instant now) {
        requirePreviewed();
        if (isOverdue(now)) {
            throw new RuleViolation(new ImportExpired());
        }
        if (encoding == FileEncoding.WINDOWS_1255 && !encodingConfirmed) {
            throw new RuleViolation(new EncodingNotConfirmed());
        }
        List<ImportRow> checked = rows().stream().map(PreviewRow::row).toList();
        List<List<DomainError>> errors = checkRows(checked, context, today);
        List<ImportRow> valid = new ArrayList<>();
        List<RejectedRow> rejectedNow = new ArrayList<>();
        for (int i = 0; i < checked.size(); i++) {
            ImportRow row = checked.get(i);
            if (errors.get(i).isEmpty()) {
                valid.add(row);
            } else {
                rejectedNow.add(new RejectedRow(row.number(), new RowErrors(errors.get(i))));
            }
        }
        if (valid.isEmpty()) {
            throw nothingToImport(rejectedNow);
        }

        ImportResult result = createCustomersAndOrders(valid, rejectedNow, context, ids, now);
        rows.clear();
        rejectedNow.forEach(row -> rejected.add(new StoredRejectedRow(row)));
        endIn(StateKind.CONFIRMED, laterOfNowAndPreviewTime(now));
        requireInvariants();
        return result;
    }

    /**
     * Refuses a confirmation that would import no row (FR-413), by throwing or returning the
     * refusal.
     *
     * <p>With a rejected row, this method throws the refusal itself, with every row's errors under
     * the summary, since a {@link RuleViolations} is built only by {@link
     * RuleViolations#throwIfAny}. A batch with no row has no error to list, and {@link
     * RuleViolations} can't be empty, so the method returns the summary alone, as a {@link
     * RuleViolation} for the caller to throw.
     *
     * @throws RuleViolations when there is a rejected row, since each one has an error
     */
    private static RuleViolation nothingToImport(List<RejectedRow> rejectedRows) {
        List<RowRefused> refusals = rejectedRows.stream()
                .flatMap(rejectedRow -> rejectedRow.errors().errors().stream()
                        .map(error -> new RowRefused(rejectedRow.rowNumber(), error)))
                .toList();
        NothingToImport summary = new NothingToImport(rejectedRows.size());
        RuleViolations.throwIfAny(summary, refusals);
        return new RuleViolation(summary);
    }

    /**
     * Discards the preview at the dispatcher's request; its rows are deleted at once (FR-399). A
     * preview past its hour can still be discarded until the sweep expires it.
     *
     * @param now the time of discarding; a time before the preview, from a clock that stepped back,
     *     is recorded as the preview's, so its state is never older than its preview (ADR-115)
     * @throws RuleViolation with {@link ImportAlreadyConfirmed}, {@link ImportDiscarded} or {@link
     *     ImportExpired}
     */
    public void discard(Instant now) {
        requirePreviewed();
        rows.clear();
        endIn(StateKind.DISCARDED, laterOfNowAndPreviewTime(now));
        requireInvariants();
    }

    /**
     * Expires a preview whose hour has passed; its rows are deleted (FR-399). The hourly sweep calls
     * it (DL §10.3).
     *
     * @param now the time of the sweep; a time before the hour has passed is refused, also one
     *     before the preview, from a clock that stepped back
     * @throws RuleViolation with {@link ImportAlreadyConfirmed}, {@link ImportDiscarded} or {@link
     *     ImportExpired}, then with {@link ImportNotYetExpired} before the hour has passed
     */
    public void expire(Instant now) {
        requirePreviewed();
        if (!isOverdue(now)) {
            throw new RuleViolation(new ImportNotYetExpired());
        }
        rows.clear();
        endIn(StateKind.EXPIRED, now);
        requireInvariants();
    }

    /**
     * The time a state change is recorded at: {@code now}, or the preview's time when a clock that
     * stepped back gives an earlier one, which {@link #checkStored} would refuse. Expiring needs no such
     * guard, because it is refused before the hour has passed.
     */
    private Instant laterOfNowAndPreviewTime(Instant now) {
        return now.isBefore(previewedAt) ? previewedAt : now;
    }

    private boolean isOverdue(Instant now) {
        return !now.isBefore(previewedAt.plus(PREVIEW_LIFETIME));
    }

    private void requirePreviewed() {
        switch (state()) {
            case State.Previewed previewed -> {}
            case State.Confirmed confirmed -> throw new RuleViolation(new ImportAlreadyConfirmed());
            case State.Discarded discarded -> throw new RuleViolation(new ImportDiscarded());
            case State.Expired expired -> throw new RuleViolation(new ImportExpired());
        }
    }

    /**
     * Every row's errors, in row order; a row's list is empty when it imports. Each row costs a
     * constant number of lookups, so a file of any length is checked in one pass.
     */
    private static List<List<DomainError>> checkRows(List<ImportRow> rows, ImportContext context, LocalDate today) {
        // What the earlier rows that import hold on each date (BR-137). Only looked up, never
        // iterated, so their order never shows.
        Map<DeliveryDate, Integer> joining = new HashMap<>();
        Map<DeliveryDate, Set<ExternalReference>> claimed = new HashMap<>();
        List<List<DomainError>> all = new ArrayList<>();
        for (ImportRow row : rows) {
            all.add(
                    switch (row) {
                        case ImportRow.Unreadable unreadable -> unreadable.fieldErrors();
                        case ImportRow.Parsed parsed -> checkLine(parsed.line(), context, today, joining, claimed);
                    });
        }
        return all;
    }

    /**
     * One parsed row's errors: its own, then those against the date's orders and the earlier rows
     * that import. Only a row with no error takes a place in its date's limit and claims its
     * reference, so a rejected row never blocks a later one (BR-137).
     */
    private static List<DomainError> checkLine(
            ImportLine line,
            ImportContext context,
            LocalDate today,
            Map<DeliveryDate, Integer> joining,
            Map<DeliveryDate, Set<ExternalReference>> claimed) {
        List<DomainError> errors = new ArrayList<>();
        Optional<OrderDefaults> defaults = switch (context.matchFor(NormalizedAddress.of(line.address()))) {
            case CustomerMatch.NoCustomer none -> {
                if (line.name().isEmpty() || line.phone().isEmpty()) {
                    errors.add(new NewCustomerNeedsNameAndPhone());
                }
                yield Optional.of(context.companyDefaults());
            }
            case CustomerMatch.OneCustomer one -> Optional.of(one.candidate().defaults());
            case CustomerMatch.SeveralCustomers several -> {
                errors.add(new AmbiguousAddress(several.customers()));
                yield Optional.empty();
            }
        };
        DeliveryDate date = line.date();
        errors.addAll(Order.problemsPlacing(line.order(), defaults, date, today));

        DateCapacity capacity = context.capacityFor(date);
        Set<ExternalReference> claimedOnDate = claimed.getOrDefault(date, Set.of());
        Optional<ExternalReference> reference = line.order().reference();
        if (reference
                .filter(own -> capacity.isReferenceTakenByAnother(own, Optional.empty()) || claimedOnDate.contains(own))
                .isPresent()) {
            errors.add(new DuplicateOrderReference(date));
        }
        int alreadyJoining = joining.getOrDefault(date, 0);
        if (capacity.orderCount() + alreadyJoining >= DateCapacity.LIMIT) {
            errors.add(new DateFull(date, DateCapacity.LIMIT));
        }
        if (errors.isEmpty()) {
            reference.ifPresent(own ->
                    claimed.computeIfAbsent(date, unused -> new HashSet<>()).add(own));
            joining.put(date, alreadyJoining + 1);
        }
        return List.copyOf(errors);
    }

    /**
     * Builds the customers and orders of the rows that import, which were checked and found clean,
     * beside the rows rejected. Rows whose addresses normalize alike share one new customer, made
     * from the first of them that imports. Each order gets its recipient from {@link #recipientOf},
     * which keeps a person the row names who is not the customer.
     */
    private static ImportResult createCustomersAndOrders(
            List<ImportRow> valid, List<RejectedRow> rejectedRows, ImportContext context, FreshIds ids, Instant now) {
        // Only looked up, never iterated: the new customers keep the order of the first row of each
        // that imports.
        Map<NormalizedAddress, CustomerMatch.Candidate> createdFor = new HashMap<>();
        List<Customer> created = new ArrayList<>();
        List<Order> orders = new ArrayList<>();
        for (ImportRow row : valid) {
            // Every row that imports is parsed: an unreadable row always carries an error, so it is
            // among the rejected rows.
            ImportLine line = ((ImportRow.Parsed) row).line();
            NormalizedAddress address = NormalizedAddress.of(line.address());
            CustomerMatch.Candidate candidate = context.matchFor(address)
                    .customer()
                    .orElseGet(() -> createdFor.computeIfAbsent(address, unused -> {
                        ContactName name = line.name().orElseThrow();
                        PhoneNumber phone = line.phone().orElseThrow();
                        Customer customer = Customer.registerFromImport(
                                CustomerId.of(ids.next()), name, phone, line.address(), context.companyDefaults(), now);
                        created.add(customer);
                        return new CustomerMatch.Candidate(customer.id(), name, phone, customer.orderDefaults());
                    }));
            OrderId order = OrderId.of(ids.next());
            OrderDetails details = line.order().withRecipient(recipientOf(line, candidate));
            orders.add(Order.createFromCheckedDetails(
                    order, candidate.id(), line.date(), details, candidate.defaults(), now));
        }
        return new ImportResult(created, orders, rejectedRows);
    }

    /**
     * The order's recipient (FR-87, ADR-115). A row that gives no recipient, and whose name or phone
     * differs from its customer's, names someone else at the address, such as a neighbour in another
     * flat: its name and phone become the recipient, so that person's messages reach them and not the
     * customer (FR-348). A row whose recipient columns are filled keeps them, and a part they leave
     * empty takes the row's name or phone where that differs from the customer's, so a recipient with
     * no phone of their own still gets the row's phone and not the customer's.
     */
    private static Recipient recipientOf(ImportLine line, CustomerMatch.Candidate customer) {
        Recipient given = line.order().recipient();
        Optional<ContactName> otherName = line.name().filter(name -> !name.equals(customer.name()));
        Optional<PhoneNumber> otherPhone = line.phone().filter(phone -> !phone.equals(customer.phone()));
        if (given.equals(Recipient.NONE)) {
            return otherName.isPresent() || otherPhone.isPresent()
                    ? new Recipient(line.name(), line.phone())
                    : Recipient.NONE;
        }
        return new Recipient(given.name().or(() -> otherName), given.phone().or(() -> otherPhone));
    }

    /**
     * The batch's ID.
     *
     * @return the ID
     */
    public ImportBatchId id() {
        return ImportBatchId.of(id);
    }

    /**
     * Where the batch is in its lifecycle.
     *
     * @return the state its kind and its stored time make
     */
    public State state() {
        return State.ofStored(state.name(), stateSince);
    }

    /** Ends the preview in a confirmed, discarded or expired state, reached at a time, in place. */
    private void endIn(StateKind ended, Instant at) {
        state = ended;
        stateSince = at;
    }

    /**
     * The hash of the file the batch came from.
     *
     * @return the hash
     */
    public FileHash hash() {
        return hash;
    }

    /**
     * How the file was decoded (FR-61, FR-313).
     *
     * @return the encoding
     */
    public FileEncoding encoding() {
        return encoding;
    }

    /**
     * When the preview was made, from which its hour counts (FR-399).
     *
     * @return the time of the preview
     */
    public Instant previewedAt() {
        return previewedAt;
    }

    /**
     * Its rows, each with the errors the preview found (FR-203).
     *
     * @return the rows in row order, unmodifiable; empty once confirmed, discarded or expired
     */
    public List<PreviewRow> rows() {
        return rows.stream().map(StoredPreviewRow::toPreviewRow).toList();
    }

    /**
     * Each row the confirmation left out, by its number with every reason, for the dispatcher to
     * read again later (FR-204, FR-414). It holds none of the rows' contents (FR-417).
     *
     * @return the rejected rows in row order, unmodifiable; empty unless confirmed
     */
    public List<RejectedRow> rejectedRows() {
        return rejected.stream().map(StoredRejectedRow::toRejectedRow).toList();
    }

    /**
     * A form that hides the batch, because it holds personal data.
     *
     * @return {@code ImportBatch[redacted]}
     */
    @Override
    public String toString() {
        return "ImportBatch[redacted]";
    }
}
