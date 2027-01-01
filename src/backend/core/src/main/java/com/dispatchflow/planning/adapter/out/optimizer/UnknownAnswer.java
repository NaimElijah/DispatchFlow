package com.dispatchflow.planning.adapter.out.optimizer;

import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * An optimizer's answer the core can't use: it holds a value the core doesn't know, an index points
 * outside the request, a part is missing or contradicts another, a value is refused, or the answer
 * is too long or can't be read. The adapter fails the solve as <em>optimizer unavailable</em> and
 * logs the reason at ERROR, since such an answer means the two sides of the contract have drifted.
 *
 * <p>It can be logged whole, since the only value it can carry from the answer is one written as a
 * code. Its reason is one of this class's constants. Its subject is one of these:
 *
 * <ul>
 *   <li>the name of the field concerned, or a domain error's code, both the core's own constants;
 *   <li>a value the answer sent, kept only when it reads as one of the contract's codes.
 * </ul>
 */
final class UnknownAnswer extends RuntimeException {

    /** A {@code kind}, cause or reason the core doesn't know. */
    static final String UNKNOWN_VALUE = "UNKNOWN_VALUE";

    /** An index outside the request's list it refers to. */
    static final String INDEX_OUT_OF_RANGE = "INDEX_OUT_OF_RANGE";

    /** A part missing, one that contradicts another, or a body or header that can't be read. */
    static final String MALFORMED = "MALFORMED";

    /**
     * A value the domain refuses, such as a leg of negative length, or too large or too precise.
     */
    static final String VALUE_REFUSED = "VALUE_REFUSED";

    /** An answer longer than the core reads. */
    static final String TOO_LARGE = "TOO_LARGE";

    /**
     * A code as the contract writes one: capitals, digits and underscores, as in {@code NO_DRIVER}.
     */
    private static final Pattern CONTRACT_CODE = Pattern.compile("[A-Z][A-Z0-9]{0,63}(_[A-Z0-9]{1,64}){0,15}");

    private final String reason;
    private final @Nullable String subject;

    /**
     * Creates the failure.
     *
     * @param reason one of this class's constants
     * @param subject what it concerns: a field's name or a domain error's code, the core's own
     *     constants, never a value the answer sent
     */
    UnknownAnswer(String reason, String subject) {
        this(reason, Optional.of(subject));
    }

    private UnknownAnswer(String reason, Optional<String> subject) {
        super("The optimizer's answer can't be mapped: " + reason);
        this.reason = reason;
        this.subject = subject.orElse(null);
    }

    /**
     * A value the answer sent that the core doesn't know, such as an exclusion cause or a failure
     * reason.
     *
     * @param sent the value, as the answer sent it
     * @return the failure, naming the value only when it reads as one of the contract's codes
     */
    static UnknownAnswer unknownValue(@Nullable String sent) {
        return new UnknownAnswer(
                UNKNOWN_VALUE,
                Optional.ofNullable(sent)
                        .filter(value -> CONTRACT_CODE.matcher(value).matches()));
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
     * @return the field's name, a domain error's code or the answer's code, or empty when there is
     *     none or the answer's value reads as no code
     */
    Optional<String> subject() {
        return Optional.ofNullable(subject);
    }
}
