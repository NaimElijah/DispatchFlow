package com.dispatchflow.shared;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Thrown when stored state can't become a valid object (DL §3.5): an aggregate's {@code @PostLoad}
 * check finds a broken invariant in what Hibernate loaded, or the code that rebuilds a stored
 * value, such as a {@link Version} or an {@link EventId}, finds it malformed (ADR-126). It is not a
 * {@link DomainError}, because no user's action caused it and no user can fix it: a damaged row is
 * an incident.
 *
 * <p>The detail names the broken rule and holds no personal data, at most a stored code such as a
 * state's name, so it carries none into a log.
 */
public final class StoredStateInvalid extends RuntimeException {

    private final String subject;
    private final String detail;

    /**
     * Creates the failure.
     *
     * @param subject the aggregate or stored value that could not be rebuilt
     * @param detail the rule the stored state breaks, with no personal data
     */
    public StoredStateInvalid(Class<?> subject, String detail) {
        super(message(subject, detail));
        this.subject = subject.getSimpleName();
        this.detail = detail;
    }

    /**
     * Creates the failure, keeping the exception that showed the state is damaged.
     *
     * <p>The cause's message is logged with this exception, so a cause must never quote a stored
     * value. A {@link RuleViolation}'s message is only its error code, so it qualifies.
     *
     * @param subject the aggregate or stored value that could not be rebuilt
     * @param detail the rule the stored state breaks, with no personal data
     * @param cause the exception raised while reading the stored state, whose message quotes no
     *     stored value
     */
    public StoredStateInvalid(Class<?> subject, String detail, Throwable cause) {
        super(message(subject, detail), Objects.requireNonNull(cause, "cause"));
        this.subject = subject.getSimpleName();
        this.detail = detail;
    }

    /**
     * Rebuilds stored state, turning a value's refusal into this failure: a stored value that a
     * kernel or domain value refuses is damaged state, not a user's mistake.
     *
     * @param subject the aggregate or stored value being rebuilt
     * @param rebuild the code that rebuilds it from stored fields
     * @param <T> what is rebuilt
     * @return what {@code rebuild} returned
     * @throws StoredStateInvalid when {@code rebuild} throws a {@link RuleViolation}; the detail
     *     names the error's code and the violation is kept as the cause
     */
    public static <T> T restoreOrThrow(Class<?> subject, Supplier<T> rebuild) {
        try {
            return rebuild.get();
        } catch (RuleViolation refused) {
            throw new StoredStateInvalid(
                    subject, "a stored value is refused with " + refused.error().code(), refused);
        }
    }

    private static String message(Class<?> subject, String detail) {
        return Objects.requireNonNull(subject, "subject").getSimpleName() + ": "
                + Objects.requireNonNull(detail, "detail");
    }

    /**
     * The aggregate or value that could not be rebuilt.
     *
     * @return its simple type name, such as {@code Plan}
     */
    public String subject() {
        return subject;
    }

    /**
     * The rule the stored state breaks.
     *
     * @return the detail given when this was thrown
     */
    public String detail() {
        return detail;
    }
}
