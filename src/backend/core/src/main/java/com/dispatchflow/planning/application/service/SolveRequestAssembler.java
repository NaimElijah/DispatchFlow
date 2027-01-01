package com.dispatchflow.planning.application.service;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.TravelTimes;
import com.dispatchflow.planning.application.port.out.plan.EvaluationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.plan.PlanLayout;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.util.Optional;

/**
 * Gathers what the optimizer is asked, and translates every other module's answer into Planning's
 * own values on the way (TS §2.1, DL §2.3 rule 1, DL §6.3): the date's orders from Customers &amp;
 * Orders' {@code OrdersForDate}, the fleet and roster from Fleet's {@code FleetFacts}, what
 * happened on the routes from Live Operations through Planning's {@code
 * ExecutionFacts.getLiveState}, asked with the plan's own routes and stops, each position's
 * service-area flag from {@code ServiceAreaCheck} (ADR-050), the settings, the configured values of
 * {@link SolveConfiguration}, and the matrix. The optimizer adapter then turns each request into
 * {@code optimization-api}'s, so no outside model reaches Planning (TS §2.1 rule 4).
 *
 * <p>Each {@code ProblemFacts.Order} copies its {@code OrderFact}'s location and service-area flag
 * as they are, so an order outside the service area drops as <em>unreachable location</em>, unless
 * its location was placed by hand (FR-320).
 *
 * <p>A daily solve builds its matrix here, which is its job's <em>building matrix</em> phase
 * (BR-75): it reuses the plan's stored matrix when that was built over the same locations, found by
 * the list's hash through {@code StoredMatrices.findMatching}, and otherwise asks {@code
 * TravelTimes.between} for a new one (ADR-052). It only reads: {@code RunSolveJob} stores the
 * request's matrix in the job's success transaction.
 *
 * <p>A re-optimization and an evaluation reuse the plan's stored matrix while it has every location
 * they need. When it lacks one, such as a new order's address in a re-optimization (FR-35), or a
 * late order's on an edit check or the publishing re-check, they ask {@code TravelTimes.between}
 * for the whole matrix again over the new list of locations (ADR-121, which amends ADR-052's "a
 * re-optimization adds rows only"). A re-optimization's new matrix replaces the stored one in its
 * job's success transaction; an evaluation runs in no job and stores none. A re-optimization then
 * adds the position rows: one {@code TravelTimes.from} call, from each vehicle's latest position,
 * one row exactly where a position exists, to every location of its matrix, depots included
 * (ADR-050, ADR-052). Which positions are usable is the optimizer's to judge (BR-80, ADR-050). The
 * assembler reads every fact outside the calling use case's transaction (DL §6.3), in read-only
 * transactions of {@link SolveRequestAssemblerChange}: first which locations the matrix must span
 * and whether the stored one serves, then, after it asks {@link TravelTimes}, the facts the request
 * is built from, against that same need (ADR-129). When an order changed between the two, so the
 * facts need a location the matrix doesn't span, the build refuses with {@code StaleVersion}, and
 * the assembler reads the need again.
 *
 * <p>Every request's {@code ProblemFacts} carries the door-window rate and the break flag, and a
 * re-optimization's request adds the lateness rate and the moved-stop cost, all from {@link
 * SolveConfiguration} (ADR-029, ADR-121). The departure allowance and a handed-over route's
 * confirmed return go to the optimizer as they are, and the optimizer applies them: the assembler
 * never folds them into the shift times (ADR-050, ADR-121). Reporting's baseline request is
 * Reporting's: its {@code BaselineRequest} is built on Reporting's side, and not here.
 *
 * <p>The plan's locks are not sent until the optimizer has a lock rule; until then {@code
 * RunSolveJob} checks the validated result with {@code Plan.locksBrokenBy} (ADR-112, ADR-121).
 *
 * <p>A daily request's vehicles are those rostered to an available driver, active and not marked
 * unavailable, because the optimizer requires a driver for every daily vehicle (ADR-105). It relies
 * on Fleet's {@code FleetFacts.getRosterOn} keeping only drivers who are active (ADR-062), so it
 * doesn't check that itself. An evaluation's vehicles are every vehicle its layout routes,
 * each rostered to the layout's driver for that route, whatever the vehicle's state and the
 * driver's availability, because the optimizer requires a driver for every vehicle. So an
 * evaluation never refuses a problem for BR-20: the calling use case checks the roster itself (see
 * {@code PublishPlan} and {@code HandOverRoute}).
 */
public final class SolveRequestAssembler {

    /**
     * How many times a daily build reads which locations its matrix must span, before it gives up
     * on facts that keep changing between that read and the build's.
     */
    public static final int MATRIX_NEED_READS = 3;

    private final TravelTimes travelTimes;
    private final SolveRequestAssemblerChange change;

    /**
     * Creates the assembler.
     *
     * @param travelTimes the road network's travel times, for a new matrix and a re-optimization's
     *     position rows (ADR-052, ADR-121)
     * @param change the read-only transaction that reads the facts
     */
    public SolveRequestAssembler(TravelTimes travelTimes, SolveRequestAssemblerChange change) {
        this.travelTimes = travelTimes;
        this.change = change;
    }

    /**
     * The daily solve a claimed job runs: the date's uncancelled orders, the vehicles rostered to
     * an available driver, the rostered drivers, the settings, the plan's pins, its drops a
     * dispatcher took off a route, the door-window rate and the break flag, and the job's solver,
     * limit and seed (FR-15, FR-19, FR-20, FR-91, FR-146, NFR-13, BR-120, FR-81). It builds or
     * reuses the matrix, and stores none (ADR-052). It carries the plan's locked routes, which the
     * adapter doesn't send until the optimizer has a lock rule (FR-147, ADR-112, ADR-121).
     *
     * <p>It reads the matrix's need, asks the road network only when the plan's stored matrix
     * doesn't serve, and builds over that matrix. An order that moved between the two reads makes
     * the build refuse with {@code StaleVersion}, and it reads the need again, {@link
     * #MATRIX_NEED_READS} times at most.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @return the request
     * @throws NotFound when no job has the ID
     * @throws NoOrdersToSolve when the date has no uncancelled order, found before the road network
     *     is asked, which fails the job as <em>no orders</em> (FR-65)
     * @throws RoadNetworkUnavailable when the road network can't be reached, which fails the job as
     *     <em>road network unavailable</em> (FR-65)
     * @throws StaleVersion when the date's orders changed between the two reads every time
     */
    public SolveRequest assembleDailySolveRequest(DeliveryDate date, JobId job) {
        for (int read = 1; ; read++) {
            SolveRequestAssemblerChange.MatrixNeed need = change.dailyMatrixNeed(date, job);
            Optional<TravelMatrix> fresh =
                    need.canUseStoredMatrix() ? Optional.empty() : Optional.of(travelTimes.between(need.locations()));
            try {
                return change.assembleDailySolveRequest(date, job, need, fresh);
            } catch (StaleVersion moved) {
                if (read == MATRIX_NEED_READS) {
                    throw moved;
                }
            }
        }
    }

    /**
     * The re-optimization a claimed job runs: the routes of the plan's current revision, what
     * happened on each up to {@code factsAt} from {@code ExecutionFacts.getLiveState} with the
     * plan's own routes and stops, each vehicle's state and last two positions with their
     * service-area flags, each handed-over route's confirmed return, the new and put-back orders,
     * the four configured values, the matrix, and the position rows from {@code TravelTimes.from}
     * (FR-35, FR-394, BR-115, BR-120, ADR-050, ADR-052). The matrix is the stored one when that has
     * every location, and otherwise a new one over the new list, from {@code TravelTimes.between}
     * (ADR-121).
     *
     * <p>It sends every vehicle of the plan, whatever its state, and every order on the current
     * revision's routes besides the date's orders, so every stop has its order and its vehicle, one
     * put back to another date included. Its put-back orders are those on the routes whose failed
     * stop a dispatcher put back for today (FR-75): the date's orders hold the order at a later
     * attempt than its failed stop's.
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param job the claimed job
     * @param factsAt the time the facts are gathered at, which becomes the proposal's fact time
     *     (BR-25)
     * @return the request
     * @throws NotFound when no job has the ID
     * @throws RoadNetworkUnavailable when the road network can't be reached
     */
    public ReoptimizationRequest assembleReoptimizationRequest(DeliveryDate date, JobId job, Instant factsAt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * The evaluation of a layout of the date's plan, against the date's facts now, the door-window
     * rate, the break flag and the plan's stored matrix (FR-23, FR-233, BR-21, FR-395, BR-120,
     * FR-81). When the stored matrix lacks a location, such as a late order's, it asks {@code
     * TravelTimes.between} for a new one over the new list, and stores none (ADR-121).
     *
     * <p>It sends every vehicle the layout routes, whatever its state, each rostered to the
     * layout's driver for that route, with that driver's shift on the date's roster, whatever their
     * availability (ADR-105). So a hand-over is judged with the new driver's shift (ADR-112), and
     * BR-20's roster check is left to the calling use case.
     *
     * <p><b>Gap until re-optimization is built.</b> It builds the daily evaluation only: no
     * reported stop, no position and no {@code now}. Whether evaluating a published plan mid-day
     * takes the daily or the re-optimization rules is open, and re-optimization decides it (see
     * {@code FeasibilityChecker}).
     *
     * <p><b>Open until solve jobs are built.</b> A layout driver with no shift on the date's roster
     * has none to send. A solve or a hand-over never leaves one, but a later roster change can, and
     * so can a driver who retired or lost the Driver role since, whom {@code
     * FleetFacts.getRosterOn} leaves out. The evaluation reads the driver's shift through {@code
     * FleetFacts.findRosteredDriver}, which reports the driver's status; solve jobs decide what it
     * sends for a driver with no shift.
     *
     * <p>To Be Implemented.
     *
     * @param date the plan's delivery date
     * @param layout the plan as it is, or as a change would leave it
     * @param planVersion the version the layout was read from
     * @return the request
     * @throws NotFound when the date has no uncancelled plan
     * @throws RoadNetworkUnavailable when the stored matrix lacks a location and the road network
     *     can't be reached; the caller then asks {@code
     *     FeasibilityChecker.createUnavailableEvaluation} for the layout's version
     */
    public EvaluationRequest assembleEvaluationRequest(DeliveryDate date, PlanLayout layout, Version planVersion) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
