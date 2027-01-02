package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.audit.application.api.Refusals;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.application.Clock;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A dispatcher creates a customer (FR-08, FR-59): {@code Customer.register} with a new ID, its
 * defaults from the form or, when the form gives none, the company's (FR-125, ADR-104).
 *
 * <p>{@link RegisterCustomerChange} holds the transaction, which builds the form's values, stores
 * the customer, writes its geocoding request (FR-12) and writes the audit record of its success
 * (ADR-129). A refused registration rolls the change back, and the use case then records the
 * refusal in a transaction of its own, through {@link Refusals} (NFR-23, ADR-110, ADR-149,
 * ADR-150). The record names no customer, since none was made.
 *
 * <p>The name, phone, address, note, default window and default service time go in as plain values
 * and become a {@code ContactName}, {@code PhoneNumber}, {@code Address}, {@code DriverNote},
 * {@code DailyWindow} and {@code ServiceTime} inside the recorded attempt. So a value the domain
 * refuses is refused and recorded (FR-377, ADR-160 decision 8): a blank name, an invalid phone, a
 * text that is over-long or holds a control character or a bidi embedding, override or isolate, an
 * inverted window, or a service time of zero or over a day.
 */
public final class RegisterCustomer {

    private final RegisterCustomerChange change;
    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the use case.
     *
     * @param change the registration's transaction
     * @param auditLog the audit trail, which a refused registration is recorded in
     * @param clock the time a refused registration is recorded at
     */
    public RegisterCustomer(RegisterCustomerChange change, AuditLog auditLog, Clock clock) {
        this.change = change;
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Registers the customer with its defaults, or the company's when the form gives none, and
     * records the outcome.
     *
     * @param actor the dispatcher
     * @param command what the form gives, as plain values
     * @return the new customer's ID and the version its first entity tag carries
     * @throws RuleViolation once its refused record is stored, with the error for the value the
     *     domain refused: {@code BlankContactName}, {@code InvalidPhoneNumber}, {@code
     *     BlankAddress}, {@code InvalidDailyWindow}, {@code NonPositiveServiceTime}, {@code
     *     ServiceTimeTooLong} or a kernel text error. A refused text or phone names its field
     *     (ADR-215)
     */
    public RegisteredCustomer register(Actor actor, Command command) {
        return Refusals.runAndRecordAnyRefusal(
                auditLog, actor.callContext(), clock.now(), List.of(), () -> change.apply(actor, command));
    }

    /**
     * What the customer form gives, as plain values the use case builds (FR-08, FR-59, ADR-160). It
     * holds personal data, so it prints redacted.
     *
     * @param name the customer's name, as typed
     * @param phone its contact phone, as typed (FR-377)
     * @param address its address, as typed
     * @param note its standing notes for drivers, as typed, if any (FR-08)
     * @param defaults its default window and service time, or empty for the company's (FR-125)
     */
    public record Command(
            String name, String phone, String address, Optional<String> note, Optional<ProposedDefaults> defaults)
            implements PersonalData {

        /** Checks every part is present, possibly empty. */
        public Command {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(phone, "phone");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(note, "note");
            Objects.requireNonNull(defaults, "defaults");
        }

        /**
         * A form that hides the customer's data.
         *
         * @return {@code Command[redacted]}
         */
        @Override
        public String toString() {
            return "Command[redacted]";
        }
    }

    /**
     * A form's default window and service time, as plain values (FR-125, ADR-104). The window's two
     * ends are wall-clock times the contract has already checked; the service time is whole minutes,
     * which the use case turns into a {@code ServiceTime}.
     *
     * @param windowStart when the customer's delivery window opens
     * @param windowEnd when it closes
     * @param serviceTimeMinutes how long a stop there takes, in whole minutes; empty leaves the
     *     customer with no default service time, not the company's
     */
    public record ProposedDefaults(LocalTime windowStart, LocalTime windowEnd, Optional<Integer> serviceTimeMinutes) {

        /** Checks every part is present, possibly empty. */
        public ProposedDefaults {
            Objects.requireNonNull(windowStart, "windowStart");
            Objects.requireNonNull(windowEnd, "windowEnd");
            Objects.requireNonNull(serviceTimeMinutes, "serviceTimeMinutes");
        }
    }
}
