package com.dispatchflow.liveops.application.api;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.RatingRequestId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.application.NotFound;

/**
 * Raises a dispatcher's alert for a fact another module heard (DL §2.2): for now only a recipient's
 * low rating, which Messaging's listener on {@code RatingReceived} reports once it is built
 * (FR-361).
 *
 * <p>To Be Implemented.
 */
public interface RaiseAlert {

    /**
     * Raises a low-rating alert for a stop. Live Operations finds the stop's plan itself, and builds
     * its {@code AlertSubject.LowRating} from it. The alert is raised once per rating request, so a
     * retried listener is safe (ADR-107 point 4).
     *
     * <p>It takes no rating: the caller has already judged it low, 1 to 4 (FR-361), and {@code
     * AlertSubject.LowRating} names only the plan, the stop and the request. The rating itself
     * stays Messaging's, which shows it on a ratings screen once that is built (FR-360).
     *
     * <p>To Be Implemented.
     *
     * @param stop the rated stop
     * @param request the rating request that was answered with a low rating
     * @param call the listener's server step
     * @throws NotFound when no plan in force holds the route that served the stop
     */
    void raiseLowRatingAlert(StopId stop, RatingRequestId request, CallContext call);
}
