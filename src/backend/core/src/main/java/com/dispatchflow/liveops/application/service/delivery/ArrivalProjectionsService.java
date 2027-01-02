package com.dispatchflow.liveops.application.service.delivery;

import com.dispatchflow.liveops.application.api.ArrivalProjections;
import com.dispatchflow.liveops.application.api.ProgressFact;
import com.dispatchflow.liveops.application.api.StopArrivalFact;
import com.dispatchflow.liveops.application.port.out.DeliveryRepository;
import com.dispatchflow.liveops.application.port.out.RouteRunRepository;
import com.dispatchflow.planning.application.api.PublishedRoutes;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.transaction.annotation.Transactional;

/**
 * Live Operations' implementation of {@link ArrivalProjections} (DL §10.4, ADR-067, ADR-114). It
 * builds each route's {@code PlannedLegs} from Planning's {@link PublishedRoutes} alone. There each
 * stop carries the window, service time and door flag its revision took it with, and its planned
 * times when it has them (a stop that joined through a late fact, or that couldn't be timed, has
 * none). So a stop whose order was since put back, cancelled after it was served, or rescheduled is
 * still there. It takes each stop's {@code StopFact} from its delivery and the route's start from
 * its run, asks the domain's {@code ArrivalProjection}, and translates the answer into {@link
 * StopArrivalFact}s (DL §2.3 rule 1).
 *
 * <p>{@link #findStopArrival(StopId, Instant)} finds the stop's route through {@code
 * PublishedRoutes.findRouteOfStop}, and answers empty when it finds none. {@link #getProgress}
 * reads only the route's run and the stop's delivery, and never asks Planning.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true)
public class ArrivalProjectionsService implements ArrivalProjections {

    private final PublishedRoutes publishedRoutes;
    private final DeliveryRepository deliveries;
    private final RouteRunRepository runs;

    /**
     * Creates the service.
     *
     * @param publishedRoutes Planning's routes in force, their stored legs and their stops' windows,
     *     service times and door flags
     * @param deliveries where deliveries are kept
     * @param runs where route runs are kept
     */
    public ArrivalProjectionsService(
            PublishedRoutes publishedRoutes, DeliveryRepository deliveries, RouteRunRepository runs) {
        this.publishedRoutes = publishedRoutes;
        this.deliveries = deliveries;
        this.runs = runs;
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public List<StopArrivalFact> listStopArrivals(DeliveryDate date, Instant now) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public Optional<StopArrivalFact> findStopArrival(StopId stop, Instant now) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public ProgressFact getProgress(RouteId route, StopId stop) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
