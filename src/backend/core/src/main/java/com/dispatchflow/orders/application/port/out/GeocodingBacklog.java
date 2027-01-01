package com.dispatchflow.orders.application.port.out;

/**
 * The geocoding lookups still waiting, which the dispatcher is told about beside the flagged
 * addresses (NFR-135, FR-64): how many wait, and whether today's cap held them back. It holds a
 * count and a yes-or-no only, so it is no personal data.
 *
 * @param waiting how many requests in the outbox still need an answer, 0 or more; one whose customer
 *     was placed by hand or has another address since doesn't
 * @param isCapReached whether today's {@value
 *     com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequests#DAILY_LOOKUPS} lookups
 *     are used up, so the ones waiting wait for the next Israel day (NFR-135)
 */
public record GeocodingBacklog(int waiting, boolean isCapReached) {}
