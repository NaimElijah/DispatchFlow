package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.TimeWindow;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The refusals of the Customers &amp; Orders context (DL §4.3). Their fields become the response's
 * parameters (ADR-043), so none carries an address, a name, a phone, a note, a location or an
 * order's reference text: a row number, a date or an ID says which thing was refused.
 */
public sealed interface OrdersError extends DomainError {

    /**
     * An order placed, rescheduled, put back or imported on a date before today (BR-116). Other
     * modules declare the same error with the same meaning.
     *
     * @param date the refused date
     */
    record DateInPast(DeliveryDate date) implements OrdersError {}

    /**
     * An order placed, rescheduled, put back or imported on a date more than a year after today
     * (BR-141).
     *
     * @param date the refused date
     * @param latest the latest date an order may have today
     */
    record DateTooFarAhead(DeliveryDate date, DeliveryDate latest) implements OrdersError {}

    /**
     * An order's time window that lies on another date than the order's (BR-35).
     *
     * @param window the refused window
     * @param date the order's date
     */
    record WindowNotOnDate(TimeWindow window, DeliveryDate date) implements OrdersError {}

    /**
     * A service time of zero or fewer seconds (BR-35, BR-124).
     *
     * @param seconds the refused duration
     */
    record NonPositiveServiceTime(long seconds) implements OrdersError {}

    /**
     * A service time longer than a day (BR-140).
     *
     * @param seconds the refused duration
     */
    record ServiceTimeTooLong(long seconds) implements OrdersError {}

    /** An order given no service time whose customer has no default one either (BR-124). */
    record NoServiceTime() implements OrdersError {}

    /**
     * An order whose reference is already taken on its date, by another uncancelled order or by an
     * earlier row of the same import that imports (FR-211, BR-137). The reference itself is not
     * named; the row number or the form says which one it is.
     *
     * @param date the date the reference is taken on
     */
    record DuplicateOrderReference(DeliveryDate date) implements OrdersError {}

    /**
     * A date with no room for one more order: its uncancelled orders, with the earlier rows of an
     * import that import there, already make up the limit (BR-101, BR-113, NFR-05). The message
     * names the limit.
     *
     * @param date the full date
     * @param limit the most uncancelled orders a date holds
     */
    record DateFull(DeliveryDate date, int limit) implements OrdersError {}

    /**
     * A change, reschedule or cancellation of an order whose current stop is marked arrived or has
     * an outcome (BR-92).
     *
     * @param order the refused order
     */
    record StopAlreadyHasFact(OrderId order) implements OrdersError {}

    /**
     * A change, reschedule, cancellation or put-back of a cancelled order, which stays cancelled
     * (DL §4.3).
     *
     * @param order the cancelled order
     */
    record OrderAlreadyCancelled(OrderId order) implements OrdersError {}

    /**
     * A put-back of an order that is neither failed nor dropped (FR-75, BR-94, BR-95).
     *
     * @param status the order's derived status
     */
    record OnlyFailedOrDroppedOrdersArePutBack(OrderStatus status) implements OrdersError {}

    /**
     * A reschedule onto the date the order is already on: moving an order means another date
     * (FR-315, DL §17).
     *
     * @param date the order's current date
     */
    record AlreadyOnThatDate(DeliveryDate date) implements OrdersError {}

    /**
     * A command on an order whose personal fields were removed after retention (NFR-257).
     *
     * @param order the anonymized order
     */
    record OrderAnonymized(OrderId order) implements OrdersError {}

    /** An address with no letter or digit, such as only spaces or punctuation (FR-08, FR-310). */
    record BlankAddress() implements OrdersError {}

    /** A customer's or a recipient's name with nothing visible in it (FR-59, FR-87). */
    record BlankContactName() implements OrdersError {}

    /**
     * A customer's default window whose start is not before its end (FR-08, BR-35).
     *
     * @param start the refused opening time
     * @param end the refused closing time
     */
    record InvalidDailyWindow(LocalTime start, LocalTime end) implements OrdersError {}

    /**
     * A normalized address that several active customers share, so it can't name one (FR-312).
     *
     * @param customers the matching customers, ordered by ID
     */
    record AmbiguousAddress(List<CustomerId> customers) implements OrdersError {

        /** Copies the customers in a fixed order, so the response lists them the same way. */
        public AmbiguousAddress {
            customers = customers.stream()
                    .sorted(Comparator.comparing(CustomerId::value))
                    .toList();
        }
    }

    /** A hand-placed location outside the company's service area (FR-320). */
    record OutsideServiceArea() implements OrdersError {}

    /**
     * Retiring a customer that a plan not yet completed uses (FR-305, DL §4.3).
     *
     * @param customer the refused customer
     * @param plans the plans that use it, ordered by ID
     */
    record CustomerInUse(CustomerId customer, List<PlanId> plans) implements OrdersError {

        /** Copies the plans in a fixed order. */
        public CustomerInUse {
            plans = plans.stream().sorted(Comparator.comparing(PlanId::value)).toList();
        }
    }

    /**
     * A change to a retired customer, retiring it again, or placing an order for it (FR-56, FR-193,
     * DL §4.3).
     *
     * @param customer the retired customer
     */
    record CustomerRetired(CustomerId customer) implements OrdersError {}

    /**
     * A command on a customer whose personal data was removed (BR-98, NFR-257).
     *
     * @param customer the anonymized customer
     */
    record CustomerAnonymized(CustomerId customer) implements OrdersError {}

    /**
     * Anonymizing a customer or an order before its retention period is over (NFR-257, ADR-075).
     * Other modules declare the same error with the same meaning.
     */
    record RetentionNotOver() implements OrdersError {}

    /** An import row that matches no customer and lacks the name or the phone to create one (FR-311). */
    record NewCustomerNeedsNameAndPhone() implements OrdersError {}

    /**
     * The summary of a confirmation refused because no row of the import is valid, so it would
     * import nothing (FR-203, FR-413, ADR-172). Each row's error follows it as a {@link RowRefused};
     * an import with no row at all has none to list. An import with at least one valid row is never
     * refused for its rejected rows: it imports the valid ones (FR-204).
     *
     * @param rejectedRows how many rows have at least one error, which is every row
     */
    record NothingToImport(int rejectedRows) implements OrdersError {}

    /**
     * One refusal of one import row, under a {@link NothingToImport} (FR-203, FR-413). A row with
     * several errors has one of these for each.
     *
     * @param row the row's number in the file (FR-412)
     * @param reason why the row is refused: a refusal as the reader found it, such as a {@link
     *     FieldUnreadable}, or a rule's, such as {@link DateFull} or the kernel's {@code
     *     NonexistentLocalTime}
     */
    record RowRefused(RowNumber row, DomainError reason) implements OrdersError {}

    /**
     * An import row left a required column blank (FR-203; BR-50 for a required weight or volume). The
     * column says which one, so the dispatcher fixes it; the error holds no cell text.
     *
     * @param column the blank column
     */
    record FieldMissing(ImportColumn column) implements OrdersError {

        /** Checks the column is given. */
        public FieldMissing {
            Objects.requireNonNull(column, "column");
        }
    }

    /**
     * An import row's column held text that is not the number, date, time or yes-or-no it needs
     * (FR-203). The column says which one. The error doesn't hold the text, which the unreadable
     * row keeps to show (ADR-228).
     *
     * @param column the unreadable column
     */
    record FieldUnreadable(ImportColumn column) implements OrdersError {

        /** Checks the column is given. */
        public FieldUnreadable {
            Objects.requireNonNull(column, "column");
        }
    }

    /**
     * An import row's column held a value its own rule refused (FR-203), such as a weight with too
     * many decimals or a priority out of range. The column says which one and {@link FieldRefusal}
     * which rule, so the response needs no kernel error type.
     *
     * @param column the refused column
     * @param refusal the rule the column's value broke
     */
    record FieldRefused(ImportColumn column, FieldRefusal refusal) implements OrdersError {

        /** Checks both parts are given. */
        public FieldRefused {
            Objects.requireNonNull(column, "column");
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * An import row whose cells do not line up with the header: {@code cells} differs from the
     * header's {@code expected} width — fewer cells than the header, or a filled cell past its last
     * column (FR-203, ADR-172 decision 11). The row's cells may have shifted, so none is read; the
     * row is rejected by its number. Neither count includes the blank cells a spreadsheet pads past
     * the last column.
     *
     * @param cells the row's cell count
     * @param expected the header's cell count
     */
    record RowWidthMismatch(int cells, int expected) implements OrdersError {

        /**
         * Checks the stored counts: a real mismatch has a non-negative cell count, at least one
         * expected column, and the two differing — were they equal the row would line up (ADR-172).
         *
         * @throws StoredStateInvalid when {@code cells < 0}, {@code expected < 1} or {@code cells
         *     == expected}: a reader bug or a damaged stored row
         */
        public RowWidthMismatch {
            if (cells < 0 || expected < 1 || cells == expected) {
                throw new StoredStateInvalid(
                        RowWidthMismatch.class, "a width mismatch has cells >= 0, expected >= 1 and the two differing");
            }
        }
    }

    /** Confirming an import read as Windows-1255 without the dispatcher's explicit confirmation (FR-313). */
    record EncodingNotConfirmed() implements OrdersError {}

    /** Confirming, discarding or expiring an import that is already confirmed (DL §9.4). */
    record ImportAlreadyConfirmed() implements OrdersError {}

    /** Confirming, discarding or expiring an import the dispatcher discarded (DL §9.4). */
    record ImportDiscarded() implements OrdersError {}

    /**
     * Confirming an import whose hour has passed, or confirming, discarding or expiring one already
     * expired (FR-399, ADR-086).
     */
    record ImportExpired() implements OrdersError {}

    /** Expiring an import preview before its hour has passed (FR-399, ADR-086). */
    record ImportNotYetExpired() implements OrdersError {}
}
