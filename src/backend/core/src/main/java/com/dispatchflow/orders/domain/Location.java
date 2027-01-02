package com.dispatchflow.orders.domain;

import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.StoredStateInvalid;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Where a customer is (DL §3.3, §17): not known yet, geocoded with the match's quality, or placed by
 * hand. A hand-placed location always wins over geocoding (BR-13, FR-215). A customer's coordinates
 * are personal data (BR-98), and {@link GeoPoint} hides them when printed.
 */
public sealed interface Location extends PersonalData {

    /**
     * The coordinates, where there are any.
     *
     * @return the point, or empty for {@link Missing}
     */
    Optional<GeoPoint> point();

    /**
     * Rebuilds a location from a customer's stored columns: what the customer's own getter and
     * Customers &amp; Orders' views call, so both read the columns one way (ADR-178 decision 3). Only
     * this module's domain and persistence adapter call it.
     *
     * @param kind the stored kind's name: {@code MISSING}, {@code GEOCODED} or {@code HAND_PLACED}
     * @param point the stored point; only a missing location has none
     * @param quality the stored match quality, which only a geocoded location has
     * @return the location
     * @throws StoredStateInvalid when the kind is unknown, or the point and quality don't fit it
     */
    static Location ofStored(String kind, @Nullable GeoPoint point, @Nullable MatchQuality quality) {
        return switch (kind) {
            case "MISSING" -> {
                if (point != null || quality != null) {
                    throw new StoredStateInvalid(Location.class, "a missing location has no point and no quality");
                }
                yield new Missing();
            }
            case "GEOCODED" -> {
                if (point == null || quality == null) {
                    throw new StoredStateInvalid(Location.class, "a geocoded location has a point and a quality");
                }
                yield new Geocoded(point, quality);
            }
            case "HAND_PLACED" -> {
                if (point == null || quality != null) {
                    throw new StoredStateInvalid(Location.class, "a hand-placed location has a point and no quality");
                }
                yield new HandPlaced(point);
            }
            default -> throw new StoredStateInvalid(Location.class, "an unknown location kind");
        };
    }

    /**
     * No coordinates: geocoding has not answered or found nothing, or the customer is anonymized.
     * An order of such a customer drops as missing location (BR-14).
     */
    record Missing() implements Location {

        @Override
        public Optional<GeoPoint> point() {
            return Optional.empty();
        }

        /**
         * A form that hides the location, because it holds personal data.
         *
         * @return {@code Location.Missing[redacted]}
         */
        @Override
        public String toString() {
            return "Location.Missing[redacted]";
        }
    }

    /**
     * Coordinates from the geocoder (FR-12).
     *
     * @param coordinates the point found
     * @param quality how well the address matched (FR-63)
     */
    record Geocoded(GeoPoint coordinates, MatchQuality quality) implements Location {

        /** Checks both parts are given. */
        public Geocoded {
            Objects.requireNonNull(coordinates, "coordinates");
            Objects.requireNonNull(quality, "quality");
        }

        @Override
        public Optional<GeoPoint> point() {
            return Optional.of(coordinates);
        }

        /**
         * A form that hides the location, because it holds personal data.
         *
         * @return {@code Location.Geocoded[redacted]}
         */
        @Override
        public String toString() {
            return "Location.Geocoded[redacted]";
        }
    }

    /**
     * Coordinates a dispatcher placed on the map (FR-14, FR-218), used for every future order until
     * the customer's address changes (FR-215, BR-104).
     *
     * @param coordinates the point placed
     */
    record HandPlaced(GeoPoint coordinates) implements Location {

        /** Checks the point is given. */
        public HandPlaced {
            Objects.requireNonNull(coordinates, "coordinates");
        }

        @Override
        public Optional<GeoPoint> point() {
            return Optional.of(coordinates);
        }

        /**
         * A form that hides the location, because it holds personal data.
         *
         * @return {@code Location.HandPlaced[redacted]}
         */
        @Override
        public String toString() {
            return "Location.HandPlaced[redacted]";
        }
    }
}
