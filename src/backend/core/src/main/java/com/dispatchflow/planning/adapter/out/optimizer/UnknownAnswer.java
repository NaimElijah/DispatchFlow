package com.dispatchflow.planning.adapter.out.optimizer;

import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * An answer the core can't map: a kind, cause or reason it doesn't know, an index outside the
 * request, a part the contract requires but the answer lacks, or a value the domain refuses. The
 * adapter answers it as <em>optimizer unavailable</em> (#198 step 4, #156 item 7) and logs its reason,
 * since such an answer means the two sides of the contract have drifted.
 *
 * <p>It carries no value from the answer, so it can be logged whole: its reason is one of this class's
 * constants, and its subject is a field's name or a code the answer sent, kept only when it reads as a
 * code.
 */
final class UnknownAnswer extends RuntimeException {

    /** A {@code kind}, cause, reason or rule the core doesn't know. */
    static final String UNKNOWN_VALUE = "UNKNOWN_VALUE";

    /** An index outside the request's list it refers to. */
    static final String INDEX_OUT_OF_RANGE = "INDEX_OUT_OF_RANGE";

    /** A part the contract requires, missing, or one that contradicts another. */
    static final String MALFORMED = "MALFORMED";

    /** A value the core's domain refuses, such as a leg of negative length. */
    static final String VALUE_REFUSED = "VALUE_REFUSED";

    /** A field's name or a code: no space, quote or other sign that free text would carry. */
    private static final Pattern CODE = Pattern.compile("[A-Za-z][A-Za-z0-9_.]{0,63}");

    private final String reason;
    private final @Nullable String subject;

    /**
     * Creates the failure.
     *
     * @param reason one of this class's constants
     * @param subject the field concerned, or the code the answer sent; dropped unless it reads as a code
     */
    UnknownAnswer(String reason, @Nullable String subject) {
        super("The optimizer's answer can't be mapped: " + reason);
        this.reason = reason;
        this.subject = subject != null && CODE.matcher(subject).matches() ? subject : null;
    }

    /**
     * Why the answer can't be mapped.
     *
     * @return one of this class's constants
     */
    String reason() {
        return reason;
    }

    /**
     * What the reason concerns.
     *
     * @return the field's name or the answer's code, or empty when there is none or it reads as no code
     */
    Optional<String> subject() {
        return Optional.ofNullable(subject);
    }
}
