package com.dispatchflow.liveops.application.service.delivery;

import com.dispatchflow.liveops.application.port.out.DeliveryRepository;
import com.dispatchflow.liveops.application.port.out.PositionLog;
import com.dispatchflow.liveops.application.port.out.RouteRunRepository;
import com.dispatchflow.planning.application.spi.ExecutionFacts;
import com.dispatchflow.planning.application.spi.LiveStateFact;
import com.dispatchflow.planning.application.spi.StartedRoutesFact;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.util.List;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live Operations' implementation of Planning's {@link ExecutionFacts} spi (DL §2.1's dashed arrow,
 * DL §2.3 rule 2): what has happened on a plan's routes, which Planning asks before it cancels a
 * plan, accepts a proposal or re-optimizes (FR-336, BR-25, BR-82, ADR-050, ADR-101). Planning names
 * its own routes and stops, so this reads only Live Operations' records: the stops' deliveries, the
 * routes' runs and their last positions. It never asks Planning back. A held report counts as no
 * fact until it is confirmed (BR-132). Each {@code LiveStopFact}'s {@code outcomeAt} is the time of
 * the stop's first recorded outcome: the report's corrected time (BR-114), or, for an outcome a
 * dispatcher recorded on the driver's behalf, the server's time of the record (FR-73). A later
 * correction keeps that time.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true)
public class ExecutionFactsService implements ExecutionFacts {

    private final DeliveryRepository deliveries;
    private final RouteRunRepository runs;
    private final PositionLog positions;

    /**
     * Creates the service.
     *
     * @param deliveries where deliveries are kept
     * @param runs where route runs are kept
     * @param positions where positions are kept
     */
    public ExecutionFactsService(DeliveryRepository deliveries, RouteRunRepository runs, PositionLog positions) {
        this.deliveries = deliveries;
        this.runs = runs;
        this.positions = positions;
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public StartedRoutesFact getStartedAmong(List<RouteId> routes, List<StopId> stops) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public List<StopId> listStopsReportedSince(List<StopId> stops, Instant since) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public LiveStateFact getLiveState(List<RouteId> routes, List<StopId> stops, Instant now) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
