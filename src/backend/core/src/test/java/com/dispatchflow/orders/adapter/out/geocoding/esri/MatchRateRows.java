package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Place;
import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Unavailable;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;

/** Invented rows and answers for the tests of the match-rate measurement; never Esri's own (ADR-200). */
final class MatchRateRows {

    /** An invented point in the Negev, where every invented place is. */
    static final double LATITUDE = 31.5;

    static final double LONGITUDE = 34.5;

    /** One degree of latitude on the sphere the distances are measured on, in metres. */
    static final double METRES_PER_DEGREE = 111_195.08;

    private MatchRateRows() {}

    static Row hebrewRow(String id) {
        return row(id, "רחוב הדוגמה 1, עיר הדוגמה", "he");
    }

    static Row row(String id, String address, String script) {
        return new Row(id, address, script, GeoPoint.of(LATITUDE, LONGITUDE), new Place("invented", id));
    }

    /** A candidate that many metres north of the known location. */
    static EsriCandidate candidate(String addrType, double score, double metresNorth) {
        return new EsriCandidate(LONGITUDE, LATITUDE + metresNorth / METRES_PER_DEGREE, score, addrType);
    }

    static Measured answeredWith(Row row, EsriCandidate... candidates) {
        return Measured.of(row, List.of(candidates));
    }

    /** The row, found at its own house, that many metres off. */
    static Measured foundMetresOff(Row row, double metresOff) {
        return answeredWith(row, candidate("PointAddress", 100, metresOff));
    }

    static Measured unavailable(Row row) {
        return new Measured(row, new Unavailable("timeout"));
    }
}
