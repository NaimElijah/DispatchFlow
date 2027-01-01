package com.dispatchflow.planning.application.port.out;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * The optimization service refused the core's request: it names a solver the optimizer doesn't hold,
 * gives a budget that solver can't honour, or describes a problem the optimizer finds invalid
 * (ADR-004, ADR-044, ADR-050). It is a defect of the request the core built, or a race with a
 * redeploy that dropped a solver, never an outage and never a domain refusal, so it is no {@code
 * DomainError} and fails loudly. Its message holds the optimizer's code only, never the request's
 * orders or places (NFR-19). The constructor refuses a text not shaped as a code (capitals, digits
 * and underscores, as the optimizer's codes are), so free text the optimizer echoed, such as a
 * coordinate or a line break, can't reach a log line through it.
 */
public final class OptimizerRefusedRequest extends RuntimeException {

    /** A code as the optimizer's contract writes one, such as {@code SOLVER_FAILED}. */
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

    private final String code;

    /**
     * Creates the error.
     *
     * @param code the optimizer's refusal code, as its contract names it
     * @throws IllegalArgumentException when the code is not one: a capital, then up to 63 capitals,
     *     digits and underscores; the value is not repeated
     */
    public OptimizerRefusedRequest(String code) {
        super("the optimizer refused the request with " + requireCode(code));
        this.code = code;
    }

    /**
     * Whether a text is a refusal code, so an adapter can tell before it creates the error.
     *
     * @param text the text, such as a refusal's {@code code}
     * @return whether it is a capital, then up to 63 capitals, digits and underscores
     */
    public static boolean isCode(String text) {
        return CODE.matcher(text).matches();
    }

    private static String requireCode(String code) {
        if (!isCode(Objects.requireNonNull(code, "code"))) {
            throw new IllegalArgumentException("the optimizer's refusal code is not a code");
        }
        return code;
    }

    /**
     * The optimizer's refusal code, for the log and the job's record.
     *
     * @return the code
     */
    public String code() {
        return code;
    }
}
