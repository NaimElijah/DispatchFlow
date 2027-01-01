package com.dispatchflow.planning.adapter.out.config;

import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Binds {@link SolveConfiguration}'s four values from the core's configuration once, at startup, so a
 * missing or refused value stops the start instead of the first solve (ADR-121 decision 1, ADR-187
 * decision 7). {@code application.properties} holds each default; an environment variable outranks
 * it, under Spring Boot's relaxed name: {@code DISPATCHFLOW_SOLVE_DOORWINDOWRATE} for {@link
 * #DOOR_WINDOW_RATE}, and so on.
 */
@Component
final class BoundSolveConfiguration implements SolveConfiguration {

    /** The door-window rate's key, 5 by default (BR-120). */
    static final String DOOR_WINDOW_RATE = "dispatchflow.solve.door-window-rate";

    /** The lateness rate's key, 5 by default (BR-115). */
    static final String LATENESS_RATE = "dispatchflow.solve.lateness-rate";

    /** The moved-stop cost's key, 5 minutes by default (BR-115). */
    static final String MOVED_STOP_COST = "dispatchflow.solve.moved-stop-cost";

    /** The break flag's key, off by default in the Alpha (FR-81, BR-105, ADR-187). */
    static final String BREAKS_RESERVED = "dispatchflow.solve.breaks-reserved";

    /** A duration written with no unit, such as {@code 5}. */
    private static final Pattern BARE_NUMBER = Pattern.compile("[+-]?\\d+");

    private final Values values;

    /**
     * Binds the values.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when a key is missing or set empty, or holds a value the solve
     *     refuses, such as a negative rate, naming the key
     * @throws org.springframework.boot.context.properties.bind.BindException when a value can't be
     *     read as its type, such as a rate that is no number, naming the key
     */
    BoundSolveConfiguration(Environment environment) {
        Binder binder = Binder.get(environment);
        BigDecimal doorWindowRate = requireSetting(binder, DOOR_WINDOW_RATE, BigDecimal.class);
        BigDecimal latenessRate = requireSetting(binder, LATENESS_RATE, BigDecimal.class);
        requireUnit(requireSetting(binder, MOVED_STOP_COST, String.class));
        Duration movedStopCost = requireSetting(binder, MOVED_STOP_COST, Duration.class);
        boolean breaksReserved = requireSetting(binder, BREAKS_RESERVED, Boolean.class);
        Factor door = toFactor(DOOR_WINDOW_RATE, doorWindowRate);
        Factor lateness = toFactor(LATENESS_RATE, latenessRate);
        try {
            this.values = new Values(door, lateness, movedStopCost, breaksReserved);
        } catch (IllegalArgumentException refused) {
            // The rates were checked as factors above, so only the moved-stop cost is left to refuse.
            throw new IllegalStateException("The solve's configured value " + MOVED_STOP_COST + " is refused", refused);
        }
    }

    @Override
    public Values values() {
        return values;
    }

    private static <T> T requireSetting(Binder binder, String key, Class<T> type) {
        return binder.bind(key, Bindable.of(type))
                .orElseThrow(() -> new IllegalStateException("The solve's configured value " + key
                        + " is missing or set empty; application.properties gives its default (ADR-187)"));
    }

    /**
     * Refuses a moved-stop cost written as a bare number, which Spring Boot would read as
     * milliseconds: {@code 5}, meant as minutes, would make moving a stop all but free.
     */
    private static void requireUnit(String movedStopCost) {
        if (BARE_NUMBER.matcher(movedStopCost.strip()).matches()) {
            throw new IllegalStateException("The solve's configured value " + MOVED_STOP_COST
                    + " needs its unit, such as 5m: a bare number would be read as milliseconds");
        }
    }

    private static Factor toFactor(String key, BigDecimal value) {
        try {
            return new Factor(value);
        } catch (IllegalArgumentException refused) {
            throw new IllegalStateException("The solve's configured value " + key + " is refused", refused);
        }
    }
}
