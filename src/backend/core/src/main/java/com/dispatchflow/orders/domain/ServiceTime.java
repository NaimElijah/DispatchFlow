package com.dispatchflow.orders.domain;

import com.dispatchflow.orders.domain.OrdersError.NonPositiveServiceTime;
import com.dispatchflow.orders.domain.OrdersError.ServiceTimeTooLong;
import com.dispatchflow.shared.RuleViolation;
import java.time.Duration;

/**
 * How long a stop occupies its vehicle, in whole seconds (BR-04): positive (BR-35, BR-124), and at
 * most a day, since no vehicle's day could hold a longer stop (BR-140). An order given none takes its
 * customer's default ({@link OrderDefaults}).
 *
 * @param seconds the duration, 1 to 86,400
 */
public record ServiceTime(long seconds) {

    private static final long MAX_SECONDS = Duration.ofDays(1).toSeconds();

    /**
     * Checks the duration.
     *
     * @throws RuleViolation with {@link NonPositiveServiceTime} when it is zero or negative, or {@link
     *     ServiceTimeTooLong} when it is longer than a day
     */
    public ServiceTime {
        if (seconds <= 0) {
            throw new RuleViolation(new NonPositiveServiceTime(seconds));
        }
        if (seconds > MAX_SECONDS) {
            throw new RuleViolation(new ServiceTimeTooLong(seconds));
        }
    }

    /**
     * Creates the duration.
     *
     * @param seconds the duration in seconds
     * @return the service time
     * @throws RuleViolation with {@link NonPositiveServiceTime} when it is zero or negative, or {@link
     *     ServiceTimeTooLong} when it is longer than a day
     */
    public static ServiceTime ofSeconds(long seconds) {
        return new ServiceTime(seconds);
    }
}
