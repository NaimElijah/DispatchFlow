package com.dispatchflow.reporting.application.service;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.reporting.application.port.out.BaselineRepository;
import com.dispatchflow.reporting.application.port.out.BaselineView;
import com.dispatchflow.reporting.application.port.out.DailySummaryView;
import com.dispatchflow.reporting.application.port.out.FailuresAndDropsView;
import com.dispatchflow.reporting.application.port.out.PlannedVsActualView;
import com.dispatchflow.reporting.application.port.out.ReportingViews;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.application.NotFound;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The daily summary's and the baseline comparison's reads (FR-38, FR-39, FR-106, FR-161). Figures
 * are computed when they are asked for, from the facts read then, so a correction made later
 * changes them (FR-333, ADR-109). Only the baseline is stored, as it was solved.
 *
 * <ul>
 *   <li>{@link ReportingViews} gives every fact of another module, from the views Planning, Live
 *       Operations and Customers &amp; Orders publish (ADR-041): the date's plan, a plan's status,
 *       planned figures, routes with their planned arrivals, stop results, actual figures, the
 *       orders cancelled now (BR-30), and the failures and drops of a range of dates. The class
 *       calls no other module's Java API for them;
 *   <li>{@link BaselineRepository} gives the plan's baseline;
 *   <li>Reporting's own domain judges those facts: {@code OnTimeRate}, {@code PlannedOnTimeRate}
 *       through {@code PlannedFigures}, and {@code Baseline.compareWith}.
 * </ul>
 *
 * <p>Every read is the dispatcher's, authorized by role from its operation (ADR-068); no driver
 * scope applies (BR-02), so no check depends on the data.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SummaryQueries {

    private final ReportingViews views;
    private final BaselineRepository baselines;

    /**
     * Creates the queries.
     *
     * @param views Reporting's read port over the views other modules publish
     * @param baselines where baselines are kept
     */
    public SummaryQueries(ReportingViews views, BaselineRepository baselines) {
        this.views = views;
        this.baselines = baselines;
    }

    /**
     * A date's daily summary, per route and in total (FR-38, FR-264, FR-265, FR-338 to FR-341,
     * FR-370, BR-129): the planned distance, driving time and driver-hours, the stops by outcome,
     * the on-time percentage, the vehicles used and the dropped orders. The stop counts, the
     * on-time percentage and the dropped orders leave out cancelled orders (BR-30).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param date the date
     * @return the summary, empty when the date has no published or completed plan
     */
    public DailySummaryView getDailySummary(Actor actor, DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * A plan set against its baseline (FR-39, FR-266, FR-269, FR-270): {@code Baseline.compareWith}
     * with the plan's status, its current figures and the orders cancelled now.
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param plan the plan
     * @return the comparison, empty while the baseline is not computed yet; what a plan whose
     *     baseline the optimizer refused gets is decided when the baseline comparison is built
     * @throws NotFound when Planning's view has no published plan with the ID
     */
    public BaselineView compareWithBaseline(Actor actor, PlanId plan) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * A date's planned distance, driving time and arrivals beside the actual ones (FR-106). The
     * actual arrivals come from {@link ReportingViews#listStopResults}; the actual distance and
     * driving time from {@link ReportingViews#getActualFigures}. Nothing measures those two from
     * the position traces yet, so both are empty (Q-40, NFR-249).
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param date the date
     * @return the comparison, empty when the date has no published or completed plan
     */
    public PlannedVsActualView comparePlannedWithActual(Actor actor, DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * The failed and dropped orders of a range of dates, for the screen to group by reason,
     * customer and driver (FR-161).
     *
     * <p>The web adapter, once built, refuses at the boundary a range longer than a named maximum,
     * so one call never reads an unbounded span of dates; that maximum is set when FR-161 is
     * planned.
     *
     * <p>To Be Implemented. FR-161 is a Should.
     *
     * @param actor the dispatcher
     * @param from the first date, included
     * @param to the last date, included; a range with {@code to} before {@code from} has none
     * @return the failures and drops of the range
     */
    public FailuresAndDropsView listFailuresAndDrops(Actor actor, DeliveryDate from, DeliveryDate to) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
