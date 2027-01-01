package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PersonalData;
import java.util.Objects;

/**
 * What the lookup of one address came to, which the geocoding job builds from the {@code
 * Geocoder}'s and the {@code RoadSnap}'s answers, in Orders' own terms (FR-12, FR-63). It names the
 * normalized address it was looked up for, so an answer that arrives after the address changed is
 * ignored (BR-104).
 *
 * <p>A lookup fails when either of the two can't be reached, refuses the call or gives an
 * unreadable answer. The outbox then hands the request out again, 15 minutes or more later (FR-64).
 * Only a failure 24 hours or more after the request was made becomes a result, {@link GaveUp}.
 */
public sealed interface GeocodeResult extends PersonalData {

    /**
     * The address the lookup was for.
     *
     * @return the normalized address
     */
    NormalizedAddress lookedUpAddress();

    /**
     * The geocoder found the address.
     *
     * @param lookedUpAddress the address the lookup was for
     * @param coordinates the point found
     * @param quality how well the address matched
     * @param metresToRoad the distance from the point to the nearest road, as the road network
     *     measures it (FR-63)
     */
    record Found(NormalizedAddress lookedUpAddress, GeoPoint coordinates, MatchQuality quality, double metresToRoad)
            implements GeocodeResult {

        /** Checks the parts are given. */
        public Found {
            Objects.requireNonNull(lookedUpAddress, "lookedUpAddress");
            Objects.requireNonNull(coordinates, "coordinates");
            Objects.requireNonNull(quality, "quality");
        }

        /**
         * A form that hides the answer, because it holds personal data.
         *
         * @return {@code GeocodeResult.Found[redacted]}
         */
        @Override
        public String toString() {
            return "GeocodeResult.Found[redacted]";
        }
    }

    /**
     * The geocoder found no match (FR-63, FR-218).
     *
     * @param lookedUpAddress the address the lookup was for
     */
    record NotFound(NormalizedAddress lookedUpAddress) implements GeocodeResult {

        /** Checks the address is given. */
        public NotFound {
            Objects.requireNonNull(lookedUpAddress, "lookedUpAddress");
        }

        /**
         * A form that hides the answer, because it holds personal data.
         *
         * @return {@code GeocodeResult.NotFound[redacted]}
         */
        @Override
        public String toString() {
            return "GeocodeResult.NotFound[redacted]";
        }
    }

    /**
     * The lookup still failed 24 hours or more after it was requested, so it is not retried (FR-64,
     * DL §12). The failure was the geocoder's, or OSRM's when asked how far the geocoder's point
     * lies from a road. Recording this result flags the customer, for a location to be placed by
     * hand.
     *
     * @param lookedUpAddress the address the lookup was for
     */
    record GaveUp(NormalizedAddress lookedUpAddress) implements GeocodeResult {

        /** Checks the address is given. */
        public GaveUp {
            Objects.requireNonNull(lookedUpAddress, "lookedUpAddress");
        }

        /**
         * A form that hides the answer, because it holds personal data.
         *
         * @return {@code GeocodeResult.GaveUp[redacted]}
         */
        @Override
        public String toString() {
            return "GeocodeResult.GaveUp[redacted]";
        }
    }
}
