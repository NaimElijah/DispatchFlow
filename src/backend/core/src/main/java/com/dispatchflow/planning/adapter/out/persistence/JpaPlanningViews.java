package com.dispatchflow.planning.adapter.out.persistence;

import com.dispatchflow.fleet.application.spi.PlanUseFact;
import com.dispatchflow.orders.application.spi.OrderPlacementFact;
import com.dispatchflow.orders.application.spi.PlacementFact;
import com.dispatchflow.planning.application.api.LaterStopFact;
import com.dispatchflow.planning.application.api.MembershipFact;
import com.dispatchflow.planning.application.api.OrderStopFact;
import com.dispatchflow.planning.application.api.PublishedRouteFact;
import com.dispatchflow.planning.application.api.RevisionChangesFact;
import com.dispatchflow.planning.application.api.RouteDriversFact;
import com.dispatchflow.planning.application.port.out.DatePlansView;
import com.dispatchflow.planning.application.port.out.PlanHistoryView;
import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.port.out.PlanningSettingsView;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.ProposalPreviewView;
import com.dispatchflow.planning.application.port.out.RouteChangesView;
import com.dispatchflow.planning.application.port.out.RouteView;
import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.plan.CheckState;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.planning.domain.plan.RouteLock;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.plan.StoredDroppedOrder;
import com.dispatchflow.planning.domain.plan.StoredPin;
import com.dispatchflow.planning.domain.plan.StoredRoutePlan;
import com.dispatchflow.planning.domain.plan.StoredStopPlan;
import com.dispatchflow.planning.domain.plan.StoredViolation;
import com.dispatchflow.planning.domain.reconciliation.LateOutcome;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.domain.solution.Withdrawal;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.planning.events.WithdrawalCause;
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
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.Clock;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads Planning's screens from its own tables, loading no aggregate (ADR-178). Each list is one
 * query across the whole plan, never one per route. A value that takes several columns is rebuilt
 * as its aggregate rebuilds it, so one that can't be rebuilt is {@link StoredStateInvalid} here
 * too. The invariants the aggregate's load check runs over the whole of it aren't checked here.
 *
 * <p>It opens no transaction. The query service that calls it runs a view's queries in one read-only
 * transaction at REPEATABLE READ, so they all see one copy of the data (ADR-178 decision 5).
 *
 * <p>It builds the planning screen's reads and a solve's progress. The port's other reads throw until
 * the use case that needs each is built.
 */
@Component
class JpaPlanningViews implements PlanningViews {

    private static final String PLANS = """
            select p.id, p.date, p.storedVersion, p.openedAt, cast(p.status as String), p.solvingJob,
                p.solvingRequestedAt, p.revision, p.cancelledAt
            from Plan p
            """;
    private static final String ROUTES = """
            select r.id, r.index, r.vehicle, r.driver, r.lock, r.check, r.withdrawalCause, r.plan,
                r.confirmedReturnDate, r.confirmedReturnSeconds
            from Plan p join p.routes r
            """;
    private static final String STOPS = """
            select r.id, s.id, s.order, s.attempt, s.plan, s.late
            from Plan p join p.routes r join r.stops s
            """;
    private static final String OF_THE_PLAN = " where p.id = :id";
    private static final String OF_THE_ROUTE = " where r.id = :id";

    private final EntityManager entityManager;

    /**
     * Creates the adapter.
     *
     * @param entityManager the transaction-bound entity manager every query runs on
     */
    JpaPlanningViews(EntityManager entityManager) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
    }

    /**
     * Lists a date's plans by when each was opened; a plan's ID, made in time order, breaks a tie.
     */
    @Override
    public DatePlansView listPlansOn(DeliveryDate date) {
        List<DatePlansView.Entry> plans = entityManager
                .createQuery(PLANS + " where p.date = :date order by p.openedAt, p.id", PlanRow.class)
                .setParameter("date", date)
                .getResultList()
                .stream()
                .map(plan -> new DatePlansView.Entry(
                        PlanId.of(plan.id()), Version.of(plan.version()), plan.status(), plan.openedAt()))
                .toList();
        return new DatePlansView(date, plans);
    }

    @Override
    public Optional<PlanWorkspaceView> findWorkspace(PlanId plan) {
        UUID id = plan.value();
        return findFirstRow(PLANS + OF_THE_PLAN, PlanRow.class, id).map(row -> {
            JournalSizes journals = findFirstRow(
                            "select size(p.undo), size(p.redo) from Plan p" + OF_THE_PLAN, JournalSizes.class, id)
                    .orElseThrow();
            return new PlanWorkspaceView(
                    plan,
                    row.date(),
                    Version.of(row.version()),
                    row.status(),
                    listRoutes(row, OF_THE_PLAN, id),
                    listRows(
                                    "select d from Plan p join p.dropped d" + OF_THE_PLAN + " order by index(d)",
                                    StoredDroppedOrder.class,
                                    id)
                            .stream()
                            .map(StoredDroppedOrder::toDroppedOrder)
                            .toList(),
                    listRows(
                            "select e from Plan p join p.excluded e" + OF_THE_PLAN + " order by index(e)",
                            ExcludedVehicle.class,
                            id),
                    listRows(
                                    "select n from Plan p join p.pins n" + OF_THE_PLAN + " order by index(n)",
                                    StoredPin.class,
                                    id)
                            .stream()
                            .map(StoredPin::toPin)
                            .toList(),
                    listViolations("select v from Plan p join p.violations v" + OF_THE_PLAN + " order by index(v)", id),
                    journals.undoable(),
                    journals.redoable());
        });
    }

    @Override
    public Optional<SolveProgressView> findProgress(JobId job, Clock clock) {
        UUID id = job.value();
        return findFirstRow("""
                        select j.plan, j.lane, j.solver, j.limit, j.requestedAt, cast(j.phase as String), j.claimedAt,
                            j.searchStartedAt, j.endedAt, j.failureReason, j.stats
                        from SolveJob j where j.id = :id
                        """, JobRow.class, id).map(row -> {
            // Read whatever the phase: violations on a job that hasn't failed are damage the phase refuses.
            List<Violation> violations = listViolations(
                    "select v from SolveJob j join j.failureViolations v where j.id = :id order by index(v)", id);
            return new SolveProgressView(
                    job,
                    row.plan(),
                    row.lane(),
                    row.solver(),
                    row.limit(),
                    row.requestedAt(),
                    row.toPhase(violations),
                    clock.now());
        });
    }

    @Override
    public Optional<RouteView> findRoute(RouteId route) {
        UUID id = route.value();
        return findFirstRow(PLANS + " join p.routes r" + OF_THE_ROUTE, PlanRow.class, id)
                .map(plan -> listRoutes(plan, OF_THE_ROUTE, id).getFirst());
    }

    /**
     * A plan's routes in its order, each with its stops in theirs.
     *
     * @param plan the plan that holds them
     * @param which the condition that names the plan or one of its routes by {@code :id}
     * @param id the plan's or the route's UUID
     */
    private List<RouteView> listRoutes(PlanRow plan, String which, UUID id) {
        Map<UUID, List<RouteView.Stop>> stops =
                listRows(STOPS + which + " order by index(r), index(s)", StopRow.class, id).stream()
                        .collect(Collectors.groupingBy(
                                StopRow::route, Collectors.mapping(StopRow::toStopView, Collectors.toList())));
        Plan.Status status = plan.status();
        return listRows(ROUTES + which + " order by index(r)", RouteRow.class, id).stream()
                .map(route -> new RouteView(
                        PlanId.of(plan.id()),
                        plan.date(),
                        status,
                        RouteId.of(route.id()),
                        route.index(),
                        route.vehicle(),
                        route.driver(),
                        Optional.ofNullable(route.lock()),
                        route.check(),
                        Optional.ofNullable(route.withdrawalCause()).map(Withdrawal::new),
                        Optional.ofNullable(route.plan()).map(StoredRoutePlan::toRoutePlan),
                        route.confirmedReturn(),
                        stops.getOrDefault(route.id(), List.of())))
                .toList();
    }

    private List<Violation> listViolations(String jpql, UUID id) {
        return listRows(jpql, StoredViolation.class, id).stream()
                .map(StoredViolation::toViolation)
                .toList();
    }

    private <T> Optional<T> findFirstRow(String jpql, Class<T> row, UUID id) {
        return listRows(jpql, row, id).stream().findFirst();
    }

    /** Runs one of this class's own constant queries, whose one parameter is {@code :id}. */
    private <T> List<T> listRows(String jpql, Class<T> row, UUID id) {
        return entityManager.createQuery(jpql, row).setParameter("id", id).getResultList();
    }

    // ---- The rows, whose components are the queries' columns in order ---------------------------

    /** One plan's own columns, its status as its stored parts. */
    private record PlanRow(
            UUID id,
            DeliveryDate date,
            Long version,
            Instant openedAt,
            String statusKind,
            @Nullable JobId solvingJob,
            @Nullable Instant solvingRequestedAt,
            @Nullable RevisionNo revision,
            @Nullable Instant cancelledAt) {

        Plan.Status status() {
            return Plan.Status.ofStored(statusKind, solvingJob, solvingRequestedAt, revision, cancelledAt);
        }
    }

    /** How many edits each of a plan's journals holds. */
    private record JournalSizes(Integer undoable, Integer redoable) {}

    /** One route's own columns. */
    private record RouteRow(
            UUID id,
            RouteIndex index,
            VehicleId vehicle,
            AccountId driver,
            @Nullable RouteLock lock,
            CheckState check,
            @Nullable WithdrawalCause withdrawalCause,
            @Nullable StoredRoutePlan plan,
            @Nullable DeliveryDate confirmedReturnDate,
            @Nullable Long confirmedReturnSeconds) {

        Optional<SolveTime> confirmedReturn() {
            if (confirmedReturnDate == null || confirmedReturnSeconds == null) {
                return Optional.empty();
            }
            return Optional.of(StoredStateInvalid.restoreOrThrow(
                    SolveTime.class, () -> SolveTime.of(confirmedReturnDate, confirmedReturnSeconds)));
        }
    }

    /** One stop's columns, beside the route that holds it. */
    private record StopRow(
            UUID route,
            UUID id,
            OrderId order,
            Attempt attempt,
            @Nullable StoredStopPlan plan,
            @Nullable LateOutcome late) {

        RouteView.Stop toStopView() {
            return new RouteView.Stop(
                    StopId.of(id),
                    order,
                    attempt,
                    Optional.ofNullable(plan).map(StoredStopPlan::toStopPlan),
                    Optional.ofNullable(late));
        }
    }

    /** One solve job's columns, its phase as its stored parts. */
    private record JobRow(
            PlanId plan,
            Lane lane,
            SolverName solver,
            SolveLimit limit,
            Instant requestedAt,
            String phaseKind,
            @Nullable Instant claimedAt,
            @Nullable Instant searchStartedAt,
            @Nullable Instant endedAt,
            @Nullable SolveFailureReason failureReason,
            SolveJob.@Nullable StoredStats stats) {

        SolveJob.Phase toPhase(List<Violation> violations) {
            return SolveJob.Phase.ofStored(
                    phaseKind,
                    requestedAt,
                    claimedAt,
                    searchStartedAt,
                    endedAt,
                    failureReason,
                    violations,
                    Optional.ofNullable(stats).map(SolveJob.StoredStats::toSolveStats));
        }
    }

    // ---- Not built yet -------------------------------------------------------------------------

    @Override
    public Optional<PlanHistoryView> findHistory(PlanId plan) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<RouteChangesView> findRouteChanges(RouteId route, int since) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<ProposalPreviewView> findProposal(ProposalId proposal) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public PlanningSettingsView getSettings() {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PublishedRouteFact> listRoutesInForceOn(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PublishedRouteFact> listRoutesInForceFrom(DeliveryDate from) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<PublishedRouteFact> findRouteInForce(RouteId route) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<MembershipFact> findMembershipAt(StopId stop, RouteId route, Instant at) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<RouteDriversFact> findDriversAt(RouteId route, Instant at) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<LaterStopFact> findLaterStop(OrderId order, Attempt attempt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<PlanId> findPlanThatEverHeld(StopId stop) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<PlanId> findPlanOfRoute(RouteId route) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public PlacementFact getPlacement(OrderId order, DeliveryDate date, Attempt attempt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<OrderPlacementFact> listPlacementsOn(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PlanId> listUnfinishedPlansUsing(List<OrderId> orders) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PlanUseFact> listPlansUsingVehicle(VehicleId vehicle, LocalDate from) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PlanUseFact> listPlansUsingDepot(DepotId depot, LocalDate from) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public List<PlanUseFact> listPlansUsingDriver(AccountId driver, LocalDate from) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<PublishedRouteFact> findRouteInForceHolding(StopId stop) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<RevisionChangesFact> changesIn(PlanId plan, int revision) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    @Override
    public Optional<OrderStopFact> findStop(OrderId order, Attempt attempt, DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
