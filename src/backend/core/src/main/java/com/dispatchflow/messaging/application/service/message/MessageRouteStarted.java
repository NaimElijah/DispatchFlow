package com.dispatchflow.messaging.application.service.message;

import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.liveops.application.api.ArrivalProjections;
import com.dispatchflow.liveops.events.RouteStarted;
import com.dispatchflow.orders.application.api.RecipientContacts;
import com.dispatchflow.planning.application.api.PublishedRoutes;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;

/**
 * Messaging's listener on Live Operations' {@code RouteStarted}: each stop of the route not yet
 * arrived at and with no outcome gets <em>out for delivery</em>, with its projected arrival rounded
 * to the nearest quarter hour (FR-351, FR-373). The route's stops and orders come from Planning's
 * {@link PublishedRoutes}, each stop's arrival and progress from Live Operations' {@link
 * ArrivalProjections#findStopArrival}, the phones from Customers &amp; Orders' {@link
 * RecipientContacts} in one call for the route's orders, and the conditions from Access's {@link
 * Company}, the settings and the phone's opt-out history. A stop the plan took off meanwhile gets
 * an empty answer from {@code findStopArrival}, and no message. Each stop's {@code
 * StopMessages.onRouteStarted} runs in a transaction of its own, with the audit record.
 *
 * <p>Delivery is at least once (ADR-064); a stop gets <em>out for delivery</em> at most once
 * (NFR-191), so a repeat adds nothing and it records no {@code ProcessedEvents} pair.
 *
 * <p>It makes no outside call and opens no transaction of its own: {@link
 * MessageRouteStartedChange#listRouteStops} reads the route, the arrivals and the phones in a
 * read-only one, and {@link MessageRouteStartedChange#apply} triggers each stop in one of its own
 * (ADR-129).
 *
 * <p>To Be Implemented. Rows: FR-351, FR-373.
 */
public final class MessageRouteStarted {

    private final Clock clock;
    private final MessageRouteStartedChange change;

    /**
     * Creates the listener's use case.
     *
     * @param clock the server's time
     * @param change the read of the route's stops, and the transaction of each stop's trigger
     */
    public MessageRouteStarted(Clock clock, MessageRouteStartedChange change) {
        this.clock = clock;
        this.change = change;
    }

    /**
     * Triggers <em>out for delivery</em> for the route's stops.
     *
     * <p>To Be Implemented.
     *
     * @param event the started route
     * @param call the listener's server step
     * @throws NotFound when a stop's order is gone, so the event is delivered again
     * @throws StaleVersion when another trigger or the sender saved the stop's messages meanwhile;
     *     the listener adapter retries the event at once, up to three times (DL §11)
     */
    public void on(RouteStarted event, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
