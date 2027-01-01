package com.dispatchflow.planning.application.port.out;

import com.dispatchflow.fleet.application.spi.PlanUseFact;
import com.dispatchflow.orders.application.spi.OrderPlacementFact;
import com.dispatchflow.orders.application.spi.PlacementFact;
import com.dispatchflow.planning.application.api.LaterStopFact;
import com.dispatchflow.planning.application.api.MembershipFact;
import com.dispatchflow.planning.application.api.OrderStopFact;
import com.dispatchflow.planning.application.api.PublishedRouteFact;
import com.dispatchflow.planning.application.api.RevisionChangesFact;
import com.dispatchflow.planning.application.api.RouteDriversFact;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.application.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Planning's read side: what its screens show, and what other modules read about its plans,
 * straight from Planning's own schema without loading an aggregate (CQRS-lite, TS §2.1 rule 5, DL
 * §3.6). The persistence adapter implements it. It never reads another module's schema (DL §2.3
 * rule 3), so a screen that needs another module's data joins it in the query class or in the
 * client.
 *
 * <p>The facts other modules read come back as Planning's {@code api} records, or as the records of
 * the {@code spi} Planning implements, so the services that implement them translate nothing twice.
 *
 * <p>To Be Implemented.
 */
public interface PlanningViews {

    /**
     * The plans of a date (FR-15, BR-34).
     *
     * @param date the date
     * @return the date's plans, possibly none
     */
    DatePlansView listPlansOn(DeliveryDate date);

    /**
     * One plan's workspace (FR-24, FR-25, FR-143, FR-151, FR-223, FR-232).
     *
     * @param plan the plan
     * @return the workspace, or empty when no plan has the ID
     */
    Optional<PlanWorkspaceView> findWorkspace(PlanId plan);

    /**
     * One plan's revisions (FR-104).
     *
     * <p>To Be Implemented.
     *
     * @param plan the plan
     * @return the history, or empty when no plan has the ID
     */
    Optional<PlanHistoryView> findHistory(PlanId plan);

    /**
     * One solve job's progress (FR-142).
     *
     * @param job the job
     * @param clock the server's clock, read once the job has been, so no time of its phase is after
     *     the answer's
     * @return the progress, or empty when no job has the ID
     */
    Optional<SolveProgressView> findProgress(JobId job, Clock clock);

    /**
     * One route as the plan holds it now (FR-24, FR-72, FR-153).
     *
     * @param route the route
     * @return the route, or empty when no plan holds it
     */
    Optional<RouteView> findRoute(RouteId route);

    /**
     * What changed on a route since a revision (FR-249).
     *
     * <p>To Be Implemented.
     *
     * @param route the route
     * @param since the revision compared from, 1 or more
     * @return the changes, or empty when no published plan holds the route at that revision
     */
    Optional<RouteChangesView> findRouteChanges(RouteId route, int since);

    /**
     * One re-optimization's preview (FR-36, FR-103, FR-334, BR-81).
     *
     * <p>To Be Implemented.
     *
     * @param proposal the proposal
     * @return the preview, or empty when no proposal has the ID
     */
    Optional<ProposalPreviewView> findProposal(ProposalId proposal);

    /**
     * The planning settings, or their starting values when an Admin never changed any (FR-183).
     *
     * <p>To Be Implemented.
     *
     * @return the settings
     */
    PlanningSettingsView getSettings();

    /**
     * Every route of a date's plan in force, from its current revision (ADR-059, ADR-067).
     *
     * <p>To Be Implemented.
     *
     * @param date the date
     * @return the routes, in the plan's order; empty when the date has no plan in force
     */
    List<PublishedRouteFact> listRoutesInForceOn(DeliveryDate date);

    /**
     * Every route of every plan in force from a date on, from each plan's current revision (FR-324,
     * ADR-059).
     *
     * <p>To Be Implemented.
     *
     * @param from the first date
     * @return the routes, by date and then in each plan's order; empty when no plan in force is
     *     that late
     */
    List<PublishedRouteFact> listRoutesInForceFrom(DeliveryDate from);

    /**
     * One route of a plan in force, from its current revision.
     *
     * <p>To Be Implemented.
     *
     * @param route the route
     * @return the route, or empty when no plan in force holds it now
     */
    Optional<PublishedRouteFact> findRouteInForce(RouteId route);

    /**
     * Whether a stop was on a route at a time, from the revision in force then, and where it is now
     * (BR-02, BR-27, BR-110, BR-132, ADR-114). An entitled stop's order and attempt come from that
     * revision too, so a report on a stop the plan no longer holds still finds them, and so do the
     * plan and its date, so a cancelled plan still names both.
     *
     * <p>To Be Implemented.
     *
     * @param stop the stop
     * @param route the route
     * @param at the corrected time (BR-114)
     * @return the membership, or empty when no plan holds or held the stop
     */
    Optional<MembershipFact> findMembershipAt(StopId stop, RouteId route, Instant at);

    /**
     * A route's driver in the revision in force at a time, and its driver now (FR-68, FR-329,
     * ADR-114).
     *
     * <p>To Be Implemented.
     *
     * @param route the route
     * @param at the corrected time (BR-114)
     * @return the drivers, or empty when no revision in force at that time holds the route
     */
    Optional<RouteDriversFact> findDriversAt(RouteId route, Instant at);

    /**
     * The stop a put-back gave an order after an attempt (FR-258, FR-404, ADR-107).
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @param attempt the earlier attempt
     * @return the next attempt's stop, or empty when no plan holds one
     */
    Optional<LaterStopFact> findLaterStop(OrderId order, Attempt attempt);

    /**
     * The plan that holds a stop, or held it in any revision, so a late outcome finds its plan
     * after the stop left it (DL §8).
     *
     * <p>To Be Implemented.
     *
     * @param stop the stop
     * @return the plan, or empty when no plan ever held the stop
     */
    Optional<PlanId> findPlanThatEverHeld(StopId stop);

    /**
     * The plan that holds a route; a route never leaves its plan (ADR-101).
     *
     * <p>To Be Implemented.
     *
     * @param route the route
     * @return the plan, or empty when no plan holds the route
     */
    Optional<PlanId> findPlanOfRoute(RouteId route);

    /**
     * Where the plan of an order's date holds one attempt (BR-33, DL §9.6). It reads the same view
     * as {@link #listPlacementsOn}, narrowed to the one order and attempt (ADR-121).
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @param date the order's delivery date, whose plans are read
     * @param attempt the attempt
     * @return the placement, or {@link PlacementFact.NotPlaced} when no plan of the date holds it
     */
    PlacementFact getPlacement(OrderId order, DeliveryDate date, Attempt attempt);

    /**
     * Where the plans of a date hold its orders (FR-76, BR-33).
     *
     * <p>To Be Implemented.
     *
     * @param date the date
     * @return one entry per order a plan of that date holds
     */
    List<OrderPlacementFact> listPlacementsOn(DeliveryDate date);

    /**
     * The plans not yet completed that serve or drop any of the given orders (BR-43). The orders
     * carry no date filter, so this is where "not yet completed" is decided (DL §4.3).
     *
     * <p>To Be Implemented.
     *
     * @param orders every order of a customer not yet anonymized, as Customers &amp; Orders names
     *     them
     * @return the plans, each once
     */
    List<PlanId> listUnfinishedPlansUsing(List<OrderId> orders);

    /**
     * The plans dated on or after a day whose routes use a vehicle (FR-305).
     *
     * <p>To Be Implemented.
     *
     * @param vehicle the vehicle
     * @param from the first date that counts
     * @return the plans, cancelled ones included
     */
    List<PlanUseFact> listPlansUsingVehicle(VehicleId vehicle, LocalDate from);

    /**
     * The plans dated on or after a day whose routes start or end at a depot (FR-305).
     *
     * <p>To Be Implemented.
     *
     * @param depot the depot
     * @param from the first date that counts
     * @return the plans, cancelled ones included
     */
    List<PlanUseFact> listPlansUsingDepot(DepotId depot, LocalDate from);

    /**
     * The plans dated on or after a day whose routes a driver drives (FR-305).
     *
     * <p>To Be Implemented.
     *
     * @param driver the driver's account
     * @param from the first date that counts
     * @return the plans, cancelled ones included
     */
    List<PlanUseFact> listPlansUsingDriver(AccountId driver, LocalDate from);

    /**
     * The route of a plan in force that holds a stop now, for {@code
     * PublishedRoutes.findRouteOfStop}.
     *
     * <p>To Be Implemented.
     *
     * @param stop the stop
     * @return the route, or empty
     */
    Optional<PublishedRouteFact> findRouteInForceHolding(StopId stop);

    /**
     * One revision's stop changes, for {@code PublishedRoutes.changesIn}.
     *
     * <p>To Be Implemented.
     *
     * @param plan the plan
     * @param revision the revision's number
     * @return the changes, or empty when the plan has no such revision
     */
    Optional<RevisionChangesFact> changesIn(PlanId plan, int revision);

    /**
     * The stop that served an order's attempt on a date, and its last route, for {@code
     * RouteMembership.findStop}.
     *
     * <p>To Be Implemented.
     *
     * @param order the order
     * @param attempt the attempt
     * @param date the date
     * @return the stop and its route, or empty
     */
    Optional<OrderStopFact> findStop(OrderId order, Attempt attempt, DeliveryDate date);
}
