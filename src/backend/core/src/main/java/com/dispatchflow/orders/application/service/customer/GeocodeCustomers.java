package com.dispatchflow.orders.application.service.customer;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.port.out.customer.RoadSnap;
import com.dispatchflow.orders.application.port.out.customer.RoadSnapUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.domain.GeocodeResult;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The geocoding job, which works the outbox (FR-12, FR-13, FR-63, FR-64, NFR-135, DL §12): it
 * claims the due requests, at most 20 a run (ADR-213) and at most what is left of the day's {@value
 * GeocodeRequests#DAILY_LOOKUPS} lookups (NFR-135), and calls the {@link Geocoder} for each outside
 * any transaction (DL §6.3). For a point found, it then asks {@link RoadSnap} how far the point
 * lies from the nearest road, still outside any transaction (ADR-085), and builds {@code
 * GeocodeResult.Found} from both answers; no match becomes {@code GeocodeResult.NotFound}. Then,
 * one customer per transaction, {@code Customer.recordGeocode} records the answer with the service
 * area and flags the doubtful ones (FR-63), and the request is done. A {@link GeocoderUnavailable}
 * or a {@link RoadSnapUnavailable} leaves the request for a next try, 15 minutes or more later;
 * after 24 hours the job records {@code GeocodeResult.GaveUp}, which leaves the customer flagged
 * for a dispatcher to place its location by hand (FR-64). Past the day's cap the requests wait for
 * the next day, and the run says so, for its schedule to log; the dispatcher is told through {@link
 * CustomerQueries#getGeocodingBacklog} (NFR-135).
 *
 * <p>Before each lookup it asks whether the answer would still be recorded: a customer whose
 * address changed or whose location was placed by hand meanwhile has its request deleted with no
 * lookup, so no lookup is paid for when its answer is already sure to be thrown away (ADR-200
 * decision 4 prices each lookup).
 *
 * <p>The {@link Geocoder} and the {@link RoadSnap} are outside calls, so this class opens no
 * transaction: {@link GeocodeCustomersChange} claims the due requests in one, and records each
 * customer's answer in one of its own (ADR-129). A {@link StaleVersion} on one customer's save
 * leaves that request for its next try and the job goes on with the rest.
 */
public final class GeocodeCustomers {

    /**
     * How long after a request was made the job keeps retrying it while a provider gives no usable
     * answer, before it gives up (FR-64).
     */
    static final Duration RETRY_WINDOW = Duration.ofHours(24);

    private final Geocoder geocoder;
    private final RoadSnap roadSnap;
    private final Clock clock;
    private final GeocodeCustomersChange change;

    /**
     * Creates the job.
     *
     * @param geocoder the outside geocoding service
     * @param roadSnap the road network's distance from a found point to the nearest road
     * @param clock the time of the job, and the Israel day the cap counts
     * @param change the transactions that claim the due requests and record each answer
     */
    public GeocodeCustomers(Geocoder geocoder, RoadSnap roadSnap, Clock clock, GeocodeCustomersChange change) {
        this.geocoder = geocoder;
        this.roadSnap = roadSnap;
        this.clock = clock;
        this.change = change;
    }

    /**
     * Works the due requests, at most 20 a run (ADR-213). A request that fails in a way the job
     * doesn't expect, such as a lock timeout or a customer that fails its load check, stays for its
     * next try, and the job goes on with the rest, so one request never stops the others.
     *
     * @param call the job's server step
     * @return how many requests were answered, given up on, or deleted because the customer no
     *     longer has that address or has a hand-placed location, and the Israel day whose cap the
     *     run found reached or used up
     * @throws RuntimeException the first unexpected failure, once every claimed request was tried,
     *     with any later ones added as suppressed
     */
    public Run geocodeDue(CallContext call) {
        Instant now = clock.now();
        int finished = 0;
        @Nullable RuntimeException firstFailure = null;
        GeocodeCustomersChange.Claim claim = change.claimDue(now);
        for (GeocodeRequest request : claim.requests()) {
            try {
                if (!change.isStillAwaited(request)) {
                    change.deleteRequest(request);
                    finished++;
                    continue;
                }
                Optional<GeocodeResult> result = geocode(request, now);
                if (result.isPresent() && tryToRecord(request, result.get(), call)) {
                    finished++;
                }
            } catch (RuntimeException failed) {
                // The application layer can't log: the schedule logs the thrown failure, value-free.
                if (firstFailure == null) {
                    firstFailure = failed;
                } else {
                    firstFailure.addSuppressed(failed);
                }
            }
        }
        if (firstFailure != null) {
            throw firstFailure;
        }
        return new Run(finished, claim.capReachedOn());
    }

    /**
     * What one run did.
     *
     * @param finishedCount how many requests were answered, given up on or deleted
     * @param capReachedOn the Israel day whose {@value GeocodeRequests#DAILY_LOOKUPS} lookups are
     *     used up, when the run found them so or used the last (NFR-135)
     */
    public record Run(int finishedCount, Optional<LocalDate> capReachedOn) {}

    /**
     * The answer for one request, from the geocoder and, for a point found, the road network; empty
     * while an outage is still within {@link #RETRY_WINDOW} of the request.
     */
    private Optional<GeocodeResult> geocode(GeocodeRequest request, Instant now) {
        NormalizedAddress address = request.address();
        try {
            Optional<GeocodeMatch> match = geocoder.lookUp(address);
            if (match.isEmpty()) {
                return Optional.of(new GeocodeResult.NotFound(address));
            }
            GeoPoint at = match.get().coordinates();
            return Optional.of(new GeocodeResult.Found(address, at, match.get().quality(), roadSnap.metresToRoad(at)));
        } catch (GeocoderUnavailable | RoadSnapUnavailable unavailable) {
            // FR-64: the claim marked the request tried, so it comes due again in 15 minutes, until 24 hours pass.
            boolean givenUp = !now.isBefore(request.requestedAt().plus(RETRY_WINDOW));
            return givenUp ? Optional.of(new GeocodeResult.GaveUp(address)) : Optional.empty();
        }
    }

    /** Records one answer in its own transaction; {@code false} when the customer changed meanwhile. */
    private boolean tryToRecord(GeocodeRequest request, GeocodeResult result, CallContext call) {
        try {
            // The clock is read again, so the audit record carries the time of this change (NFR-93).
            change.record(request, result, clock.now(), call);
            return true;
        } catch (StaleVersion stale) {
            // The request stays and comes due again, when the customer's current version is read anew.
            return false;
        }
    }
}
