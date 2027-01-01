package com.dispatchflow.fleet.application.spi;

import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlanId;
import java.util.Objects;

/**
 * One plan that uses a depot, a vehicle or a driver, as Planning answers; Fleet translates it into
 * its own {@code PlanUse} (DL §4.2, FR-305).
 *
 * <p>To Be Implemented.
 *
 * @param plan the plan
 * @param date the plan's delivery date
 * @param isCancelled whether the plan is cancelled
 */
public record PlanUseFact(PlanId plan, DeliveryDate date, boolean isCancelled) {

    /** Checks the plan and the date are present. */
    public PlanUseFact {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(date, "date");
    }
}
