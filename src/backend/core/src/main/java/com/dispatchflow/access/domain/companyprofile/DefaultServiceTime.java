package com.dispatchflow.access.domain.companyprofile;

import com.dispatchflow.access.domain.AccessError.DefaultServiceTimeTooLong;
import com.dispatchflow.access.domain.AccessError.NonPositiveDefaultServiceTime;
import com.dispatchflow.shared.RuleViolation;
import java.time.Duration;

/**
 * The service duration a new customer starts with, in whole seconds, which must be positive
 * (FR-184) and at most a day (BR-140). Access models it itself, because its domain imports nothing
 * from Customers &amp; Orders, which reads it through Access's API (DL §2.3 rule 1; ADR-104). Its
 * limit may not pass that of an order's service time there, or a customer registered with this
 * default would be refused.
 *
 * @param seconds the duration, 1 to 86,400
 */
public record DefaultServiceTime(long seconds) {

    private static final long MAX_SECONDS = Duration.ofDays(1).toSeconds();

    /**
     * Checks the duration.
     *
     * @throws RuleViolation with {@link NonPositiveDefaultServiceTime} when it is zero or negative, or
     *     {@link DefaultServiceTimeTooLong} when it is longer than a day
     */
    public DefaultServiceTime {
        if (seconds <= 0) {
            throw new RuleViolation(new NonPositiveDefaultServiceTime(seconds));
        }
        if (seconds > MAX_SECONDS) {
            throw new RuleViolation(new DefaultServiceTimeTooLong(seconds));
        }
    }
}
