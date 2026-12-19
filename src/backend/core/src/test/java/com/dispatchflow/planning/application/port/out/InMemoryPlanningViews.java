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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link PlanningViews} in memory, for the query services' tests: it answers the views a test gave it,
 * and nothing for any other ID. It keeps the time a progress was asked at, which the caller's clock
 * gives.
 */
public final class InMemoryPlanningViews implements PlanningViews {

    private static final String NOT_READ_YET = "no test reads this view yet";

    private final Map<DeliveryDate, List<DatePlansView.Entry>> plansByDate = new HashMap<>();
    private final Map<PlanId, PlanWorkspaceView> workspaces = new HashMap<>();
    private final Map<RouteId, RouteView> routes = new HashMap<>();
    private final Map<JobId, SolveProgressView> jobs = new HashMap<>();

    /**
     * Stores a plan, so its date lists it, its workspace is read and so is each of its routes.
     *
     * @param workspace the plan's workspace
     * @param openedAt when the plan was opened
     */
    public void add(PlanWorkspaceView workspace, Instant openedAt) {
        plansByDate
                .computeIfAbsent(workspace.date(), date -> new ArrayList<>())
                .add(new DatePlansView.Entry(workspace.plan(), workspace.version(), workspace.status(), openedAt));
        workspaces.put(workspace.plan(), workspace);
        workspace.routes().forEach(route -> routes.put(route.route(), route));
    }

    /**
     * Stores a job's progress.
     *
     * @param progress the progress, whose time of reading each read replaces
     */
    public void add(SolveProgressView progress) {
        jobs.put(progress.job(), progress);
    }

    @Override
    public DatePlansView plansOn(DeliveryDate date) {
        return new DatePlansView(date, plansByDate.getOrDefault(date, List.of()));
    }

    @Override
    public Optional<PlanWorkspaceView> workspace(PlanId plan) {
        return Optional.ofNullable(workspaces.get(plan));
    }

    @Override
    public Optional<RouteView> route(RouteId route) {
        return Optional.ofNullable(routes.get(route));
    }

    @Override
    public Optional<SolveProgressView> progress(JobId job, Clock clock) {
        return Optional.ofNullable(jobs.get(job))
                .map(stored -> new SolveProgressView(
                        stored.job(),
                        stored.plan(),
                        stored.lane(),
                        stored.solver(),
                        stored.limit(),
                        stored.requestedAt(),
                        stored.phase(),
                        clock.now()));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PlanHistoryView> history(PlanId plan) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<RouteChangesView> routeChanges(RouteId route, int since) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<ProposalPreviewView> proposal(ProposalId proposal) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public PlanningSettingsView settings() {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PublishedRouteFact> routesInForceOn(DeliveryDate date) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PublishedRouteFact> routesInForceFrom(DeliveryDate from) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PublishedRouteFact> routeInForce(RouteId route) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<MembershipFact> membershipAt(StopId stop, RouteId route, Instant at) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<RouteDriversFact> driversAt(RouteId route, Instant at) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<LaterStopFact> laterStopOf(OrderId order, Attempt attempt) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PlanId> planOfStop(StopId stop) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PlanId> planOfRoute(RouteId route) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public PlacementFact placementOf(OrderId order, DeliveryDate date, Attempt attempt) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<OrderPlacementFact> placementsOn(DeliveryDate date) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PlanId> unfinishedPlansUsing(List<OrderId> orders) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PlanUseFact> plansUsingVehicle(VehicleId vehicle, LocalDate from) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PlanUseFact> plansUsingDepot(DepotId depot, LocalDate from) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PlanUseFact> plansUsingDriver(AccountId driver, LocalDate from) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PublishedRouteFact> routeInForceHolding(StopId stop) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<RevisionChangesFact> changesIn(PlanId plan, int revision) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<OrderStopFact> stopOf(OrderId order, Attempt attempt, DeliveryDate date) {
        throw new UnsupportedOperationException(NOT_READ_YET);
    }
}
