package com.dispatchflow.orders.application.service.order;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.AuditedRecord;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A dispatcher enters an order through the form (FR-09): {@code Order.place} on the date's
 * capacity, read under the date's lock (BR-101, BR-113, ADR-060), with the customer's defaults for
 * a window or service time left blank (BR-49, BR-124). The order may carry an outside reference
 * (FR-85), access details (FR-86), its own recipient (FR-87) and its own note (FR-135); its
 * reference must be free among the date's uncancelled orders (FR-211). Leave-at-door orders are not
 * in the Alpha, so a placed order is never left at the door (FR-364). An order added to a date
 * whose plan is published reaches the routes through a re-optimization (FR-11). A retired or
 * anonymized customer gets no new order (FR-193).
 *
 * <p>{@link PlaceOrderChange} holds the transaction, which builds the form's values, places the
 * order, stores it and writes the audit record of its success (ADR-129). A refused placing rolls
 * the change back, and the use case then records the refusal in a transaction of its own, through
 * {@link Refusals}, naming the customer the order was for (NFR-23, ADR-110, ADR-149, ADR-150).
 *
 * <p>The date, the window, the quantities, the service time, the priority and the texts go in as
 * plain values and become domain values inside the recorded attempt. So a value the domain refuses
 * is refused and recorded (ADR-150 decision 1, ADR-160 decision 8), such as a year outside 1 to
 * 9999, a window in the hour the clock skips, a text that is over-long or holds a control character
 * or a bidi embedding, override or isolate, or an invalid phone. {@link PlaceOrderChange#apply}
 * lists them all.
 */
public final class PlaceOrder {

    private final PlaceOrderChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the placing's transaction
     * @param auditLog the audit trail, which a refused placing is recorded in
     * @param clock the time a refused placing is recorded at
     */
    public PlaceOrder(PlaceOrderChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Places the order and records the outcome.
     *
     * @param actor the dispatcher
     * @param command what the form gives, as plain values
     * @return the new order's ID and the version its first entity tag carries
     * @throws NotFound when no customer has the ID, once its refused record is stored
     * @throws RuleViolation once its refused record is stored, with the first of, in this order:
     *     {@code CustomerAnonymized} or {@code CustomerRetired} (FR-193); a value the domain refused,
     *     as {@link PlaceOrderChange#apply} lists them; {@code DateInPast} (BR-116) or {@code
     *     DateTooFarAhead} (BR-141); {@code NonexistentLocalTime} when the customer's default window
     *     falls in the hour the clock skips on the date (BR-111); {@code NoServiceTime} (BR-124);
     *     {@code DuplicateOrderReference} (FR-211); {@code DateFull} (BR-101)
     */
    public PlacedOrder place(Actor actor, Command command) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog,
                actor.callContext(),
                clock.now(),
                List.of(AuditedRecord.of(command.customer())),
                () -> change.apply(actor, command));
    }

    /**
     * What the order form gives, as plain values the use case builds (FR-09, ADR-160). It holds
     * personal data, so it prints redacted.
     *
     * @param customer the order's customer
     * @param date the delivery date, as the request gave it
     * @param window its own window on the date, or empty for the customer's default (BR-49)
     * @param weightKilograms the weight demand in kilograms (BR-50)
     * @param volumeLitres the volume demand in litres (BR-50)
     * @param serviceTimeMinutes its own service time in whole minutes, or empty for the customer's
     *     default (BR-124)
     * @param priority 1 to 5, or empty for the default 3 (BR-53)
     * @param reference its outside reference, as typed, if any (FR-85)
     * @param note its own delivery note, as typed, if any (FR-135)
     * @param recipientName its own recipient's name, as typed, if any (FR-87)
     * @param recipientPhone its own recipient's phone, as typed, if any (FR-87, FR-377)
     * @param floor its floor, as typed, if any (FR-86)
     * @param apartment its apartment, as typed, if any (FR-86)
     * @param entranceCode its entrance code, as typed, if any (FR-86)
     */
    public record Command(
            CustomerId customer,
            LocalDate date,
            Optional<ProposedWindow> window,
            BigDecimal weightKilograms,
            BigDecimal volumeLitres,
            Optional<Integer> serviceTimeMinutes,
            Optional<Integer> priority,
            Optional<String> reference,
            Optional<String> note,
            Optional<String> recipientName,
            Optional<String> recipientPhone,
            Optional<String> floor,
            Optional<String> apartment,
            Optional<String> entranceCode)
            implements PersonalData {

        /** Checks every part is present, possibly empty. */
        public Command {
            Objects.requireNonNull(customer, "customer");
            Objects.requireNonNull(date, "date");
            Objects.requireNonNull(window, "window");
            Objects.requireNonNull(weightKilograms, "weightKilograms");
            Objects.requireNonNull(volumeLitres, "volumeLitres");
            Objects.requireNonNull(serviceTimeMinutes, "serviceTimeMinutes");
            Objects.requireNonNull(priority, "priority");
            Objects.requireNonNull(reference, "reference");
            Objects.requireNonNull(note, "note");
            Objects.requireNonNull(recipientName, "recipientName");
            Objects.requireNonNull(recipientPhone, "recipientPhone");
            Objects.requireNonNull(floor, "floor");
            Objects.requireNonNull(apartment, "apartment");
            Objects.requireNonNull(entranceCode, "entranceCode");
        }

        /**
         * A form that hides the order's data.
         *
         * @return {@code Command[redacted]}
         */
        @Override
        public String toString() {
            return "Command[redacted]";
        }
    }

    /**
     * An order's own window, as two wall-clock times on its date, whose {@code HH:mm} form the
     * contract has already checked; the use case places them on the date (BR-35, BR-111).
     *
     * @param start when the window opens
     * @param end when it closes
     */
    public record ProposedWindow(LocalTime start, LocalTime end) {

        /** Checks both ends are present. */
        public ProposedWindow {
            Objects.requireNonNull(start, "start");
            Objects.requireNonNull(end, "end");
        }
    }
}
