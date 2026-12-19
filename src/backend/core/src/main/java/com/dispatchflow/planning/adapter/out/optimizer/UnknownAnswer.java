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
 * <p>It carries no value from the answer but a code, so it can be logged whole: its reason is one of
 * this class's constants, and its subject is the field it concerns or a code of the domain's, both
 * the core's own constants, or a value the answer sent, kept only when it reads as one of the
 * contract's codes.
 */
final class UnknownAnswer extends RuntimeException {

    /** A {@code kind}, cause, reason or rule the core doesn't know. */
    static final String UNKNOWN_VALUE = "UNKNOWN_VALUE";

    /** An index outside the request's list it refers to. */
    static final String INDEX_OUT_OF_RANGE = "INDEX_OUT_OF_RANGE";

    /** A part the contract requires, missing, or one that contradicts another. */
    static final String MALFORMED = "MALFORMED";

    /** A value the core's domain refuses, such as a leg of negative length, or one too large to hold. */
    static final String VALUE_REFUSED = "VALUE_REFUSED";

    /** An answer longer than the core reads. */
    static final String TOO_LARGE = "TOO_LARGE";

    /** A code as the contract writes one, in capitals and underscores, such as {@code SOLVER_FAILED}. */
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
