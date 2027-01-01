package com.dispatchflow.planning.application.api;

import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.util.Optional;

/**
 * Planning's answers on which route held a stop when, read from the stored revisions (DL §2.2, DL
 * §8, ADR-059, ADR-114). Live Operations judges a report, starts and finishes a route run, and
 * checks a correction after a put-back by them; Recipient Messaging finds the stop of a changed
 * delivery.
 *
 * <p>To Be Implemented.
 */
public interface RouteMembership {

    /**
     * Whether a stop was on a report's route at the report's corrected time, who drove the route
     * then and now, which order and attempt the stop served in the revision in force then, and
     * where the stop is now (BR-02, BR-27, BR-110, BR-132, ADR-114). The order and attempt come
     * from that revision, not the current plan, so a late report on a stop the plan has since taken
     * off still creates its {@code Delivery}.
     *
     * <p>To Be Implemented.
     *
     * @param stop the reported stop
     * @param route the route the report came from
     * @param correctedTime the report's corrected time (BR-114)
     * @return the plan that holds or held the stop and its date, the entitlement, with the stop's
     *     order and attempt when it was on the route, and the stop's whereabouts
     * @throws NotFound when no plan holds or held the stop
     */
    MembershipFact getMembershipAt(StopId stop, RouteId route, Instant correctedTime);

    /**
     * A route's driver at a corrected time and its driver now, for a route's start or finish,
     * which name no stop (FR-68, FR-329, ADR-114).
     *
     * <p>To Be Implemented.
     *
     * @param route the route
     * @param correctedTime the report's corrected time (BR-114)
     * @return the drivers, or empty when no revision in force at that time holds the route
     * @throws NotFound when no plan holds the route
     */
    Optional<RouteDriversFact> findDriversAt(RouteId route, Instant correctedTime);

    /**
     * The stop a put-back gave the order after an attempt, if it was put back (FR-258, FR-404,
     * ADR-107).
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @param attempt the attempt whose stop is being corrected
     * @return the next attempt's stop, or empty when no plan holds one, as when the order was not
     *     put back after the attempt
     */
    Optional<LaterStopFact> findLaterStop(OrderId order, Attempt attempt);

    /**
     * The stop that served an order's attempt on a date, and the route that last held it, even
     * after Planning took the stop off (ADR-059). Recipient Messaging tells a recipient their
     * delivery changed from it (FR-354).
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @param attempt the attempt
     * @param date the date whose plan held it
     * @return the stop and its route, or empty when no revision of that date's plan held the
     *     attempt
     */
    Optional<OrderStopFact> findStop(OrderId order, Attempt attempt, DeliveryDate date);
}
