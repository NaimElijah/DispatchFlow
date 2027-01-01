package com.dispatchflow.planning.application.service.plan;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.fleet.application.api.FleetFacts;
import com.dispatchflow.orders.application.api.OrdersForDate;
import com.dispatchflow.planning.application.port.out.DatePlansView;
import com.dispatchflow.planning.application.port.out.PlanHistoryView;
import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.plan.PreflightView;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.application.NotFound;
import java.time.LocalDate;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reads behind the dispatcher's planning screens: a date's plans, a plan's workspace on the
 * map, the timeline and the table, the pre-flight check before a solve, and a plan's history
 * (FR-18, FR-24, FR-25, FR-104, FR-141, FR-143, FR-144, FR-148 to FR-151, FR-223, FR-230 to FR-232,
 * FR-240, FR-241, FR-385).
 *
 * <p>These are an Admin's and a Dispatcher's screens. Until the handler's role check from the
 * operation's {@code x-capability} is built (#171, ADR-068), this class is what keeps anyone else
 * out of {@link #listForDate} and {@link #getWorkspace}, and afterwards it is the second check. An
 * account that is neither an Admin's nor a Dispatcher's finds no plan here, not even a published
 * one, because the routes of other drivers are not a driver's to see (BR-02, BR-41). It gets the
 * answer a plan that doesn't exist gets, so the refusal says nothing about the plan.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PlanQueries {

    private static final String KIND = Plan.class.getSimpleName();

    private final PlanningViews views;
    private final FleetFacts fleetFacts;
    private final OrdersForDate ordersForDate;

    /**
     * Creates the queries.
     *
     * @param views Planning's read side
     * @param fleetFacts Fleet's register and roster, for the pre-flight check
     * @param ordersForDate the date's orders, for the pre-flight check
     */
    public PlanQueries(PlanningViews views, FleetFacts fleetFacts, OrdersForDate ordersForDate) {
        this.views = views;
        this.fleetFacts = fleetFacts;
        this.ordersForDate = ordersForDate;
    }

    /**
     * Lists a date's plans, so the dispatcher opens the date's plan or creates one (FR-15, BR-34).
     * It takes the date as the request gave it, because only the domain can refuse its year
     * (ADR-160 decision 8); a refused read leaves no audit record (ADR-120 decision 1).
     *
     * @param actor the dispatcher
     * @param date the date, as the request gave it
     * @return the date's plans, possibly none; always none for an account that is neither an
     *     Admin's nor a Dispatcher's
     * @throws com.dispatchflow.shared.RuleViolation with the kernel's {@code DateOutOfRange} for a
     *     year outside 1 to 9999
     */
    public DatePlansView listForDate(Actor actor, LocalDate date) {
        DeliveryDate deliveryDate = DeliveryDate.of(date);
        return actor.isAdminOrDispatcher()
                ? views.listPlansOn(deliveryDate)
                : new DatePlansView(deliveryDate, List.of());
    }

    /**
     * Returns a plan's workspace: its routes, stops, drops with their reasons, violations, pins and
     * journal (FR-18, FR-24, FR-25, FR-143, FR-144, FR-148 to FR-151, FR-223, FR-232, FR-241,
     * FR-385).
     *
     * @param actor the dispatcher
     * @param plan the plan
     * @return the workspace
     * @throws NotFound when no plan has the ID, or the account is neither an Admin's nor a
     *     Dispatcher's
     */
    public PlanWorkspaceView getWorkspace(Actor actor, PlanId plan) {
        if (!actor.isAdminOrDispatcher()) {
            throw new NotFound(KIND, plan.value());
        }
        return views.findWorkspace(plan).orElseThrow(() -> new NotFound(KIND, plan.value()));
    }

    /**
     * Returns the pre-flight check before a solve, read from the plan's date's orders and roster
     * now (FR-141, FR-230, FR-231).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param plan the plan about to be solved
     * @return the known causes of drops or a failed solve; a clean check promises nothing (FR-231)
     * @throws NotFound when no plan has the ID
     */
    public PreflightView getPreflight(Actor actor, PlanId plan) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * Returns a plan's revisions: who made each, when, why, and which routes it changed (FR-104).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param plan the plan
     * @return the history
     * @throws NotFound when no plan has the ID
     */
    public PlanHistoryView getHistory(Actor actor, PlanId plan) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
