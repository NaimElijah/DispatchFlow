package com.dispatchflow.planning.application.service.plan;

import com.dispatchflow.planning.application.api.LaterStopFact;
import com.dispatchflow.planning.application.api.MembershipFact;
import com.dispatchflow.planning.application.api.OrderStopFact;
import com.dispatchflow.planning.application.api.RouteDriversFact;
import com.dispatchflow.planning.application.api.RouteMembership;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planning's implementation of {@link RouteMembership}: it reads the stored revisions through {@link
 * PlanningViews}, never by loading a plan, because a plan doesn't load its past revisions (DL §4.4,
 * ADR-059, ADR-114).
 *
 * <p>{@code getMembershipAt} fills {@code EntitlementFact.OnRoute}'s order and attempt from the
 * stop in the revision in force at the corrected time, not from the plan as it is now, so a late
 * report on a stop the plan no longer holds still names the order and attempt it served (BR-110,
 * FR-258).
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RouteMembershipService implements RouteMembership {

    private final PlanningViews views;

    /**
     * Creates the service.
     *
     * @param views Planning's read side, with the stored revisions
     */
    public RouteMembershipService(PlanningViews views) {
        this.views = views;
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public MembershipFact getMembershipAt(StopId stop, RouteId route, Instant correctedTime) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public Optional<RouteDriversFact> findDriversAt(RouteId route, Instant correctedTime) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public Optional<LaterStopFact> findLaterStop(OrderId order, Attempt attempt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public Optional<OrderStopFact> findStop(OrderId order, Attempt attempt, DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
