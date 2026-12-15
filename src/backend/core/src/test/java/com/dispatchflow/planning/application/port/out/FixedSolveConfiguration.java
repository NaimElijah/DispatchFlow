package com.dispatchflow.planning.application.port.out;

import java.math.BigDecimal;
import java.time.Duration;

/** {@link SolveConfiguration} that answers the values it was given. */
public final class FixedSolveConfiguration implements SolveConfiguration {

    /** The defaults of ADR-187: rates of 5, a moved stop at 5 minutes, and no break reserved. */
    public static final Values DEFAULTS = new Values(
            new Factor(BigDecimal.valueOf(5)), new Factor(BigDecimal.valueOf(5)), Duration.ofMinutes(5), false);

    private final Values values;

    /**
     * Creates the configuration.
     *
     * @param values the values it answers
     */
    public FixedSolveConfiguration(Values values) {
        this.values = values;
    }

    @Override
    public Values values() {
        return values;
    }
}
