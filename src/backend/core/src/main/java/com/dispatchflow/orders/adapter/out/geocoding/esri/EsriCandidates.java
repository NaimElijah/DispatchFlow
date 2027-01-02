package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.RuleViolation;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Maps Esri's candidates to our match quality (ADR-173 decision 2, as ADR-200 decision 3 amends it).
 * These rules are tried in this order, and the first that fits decides:
 *
 * <ol>
 *   <li>no candidate: no match;
 *   <li>the top two within {@value #AMBIGUITY_SCORE_GAP} points of each other and more than {@value
 *       #DIFFERENT_PLACES_METRES} metres apart: {@link MatchQuality#AMBIGUOUS}, at the top one's
 *       point, whatever their types and scores;
 *   <li>a house-level top candidate scored {@value #EXACT_SCORE} or more: {@link MatchQuality#EXACT};
 *   <li>anything else, a house scored lower, a street, a town or a type this table doesn't name:
 *       {@link MatchQuality#PARTIAL}, with Esri's point kept.
 * </ol>
 *
 * <p>No score turns an answer into "no match": a cut-off for that takes a new ADR, from the
 * match-rate measurement's results. The two score thresholds are ADR-173's starting values, and
 * changing one takes a new ADR too.
 */
final class EsriCandidates {

    /** The lowest score at which a house-level answer is exact (ADR-173 decision 2). */
    static final double EXACT_SCORE = 90;

    /** The most points two candidates may differ by and still compete (ADR-173 decision 2). */
    static final double AMBIGUITY_SCORE_GAP = 5;

    /**
     * How far apart two candidates must be to be different places, in metres. It is sized for
     * house-level answers (ADR-200 decision 3): a building and its neighbours sit within it, two
     * houses of one name in different streets don't. The match-rate measurement records the
     * distance between each lookup's two candidates, which is what tunes it.
     */
    static final double DIFFERENT_PLACES_METRES = 100;

    /** Esri's answer types that place a house: its own point, or one interpolated along its street. */
    static final Set<String> HOUSE_LEVEL = Set.of("PointAddress", "StreetAddress", "StreetAddressExt");

    private static final double EARTH_RADIUS_METRES = 6_371_008.8;

    private EsriCandidates() {}

    /**
     * Maps one answer's candidates to our match, by the rules in the class comment.
     *
     * @param candidates the candidates of one answer, in any order
     * @return the match with the top candidate's answer type and score, or empty when there is no
     *     candidate
     * @throws GeocoderUnavailable when the top candidate's point isn't valid WGS 84 degrees, since
     *     the answer can't then be read
     */
    static Optional<ProviderAnswer> toProviderAnswer(List<EsriCandidate> candidates) {
        List<EsriCandidate> ranked = sortBestFirst(candidates);
        if (ranked.isEmpty()) {
            return Optional.empty();
        }
        EsriCandidate top = ranked.getFirst();
        MatchQuality quality =
                ranked.size() > 1 && isAmbiguous(top, ranked.get(1)) ? MatchQuality.AMBIGUOUS : matchQualityOf(top);
        return Optional.of(new ProviderAnswer(new GeocodeMatch(pointOf(top), quality), top.addrType(), top.score()));
    }

    /** The candidates, the best score first. */
    static List<EsriCandidate> sortBestFirst(List<EsriCandidate> candidates) {
        return candidates.stream()
                .sorted(Comparator.comparingDouble(EsriCandidate::score).reversed())
                .toList();
    }

    private static boolean isAmbiguous(EsriCandidate top, EsriCandidate second) {
        return top.score() - second.score() <= AMBIGUITY_SCORE_GAP
                && metresBetween(top, second) > DIFFERENT_PLACES_METRES;
    }

    private static MatchQuality matchQualityOf(EsriCandidate top) {
        return HOUSE_LEVEL.contains(top.addrType()) && top.score() >= EXACT_SCORE
                ? MatchQuality.EXACT
                : MatchQuality.PARTIAL;
    }

    private static GeoPoint pointOf(EsriCandidate candidate) {
        try {
            return GeoPoint.of(candidate.latitude(), candidate.longitude());
        } catch (RuleViolation outOfRange) {
            // EsriClient refuses a point out of range, logging it; this guards a caller that doesn't.
            throw new GeocoderUnavailable(EsriClient.UNREADABLE);
        }
    }

    /** The great-circle distance between two candidates, in metres. */
    static double metresBetween(EsriCandidate a, EsriCandidate b) {
        return metresBetween(a.latitude(), a.longitude(), b.latitude(), b.longitude());
    }

    /** The great-circle distance between two points in WGS 84 degrees, in metres, by the haversine formula. */
    static double metresBetween(double latitudeA, double longitudeA, double latitudeB, double longitudeB) {
        double radiansA = Math.toRadians(latitudeA);
        double radiansB = Math.toRadians(latitudeB);
        double halfLatitude = (radiansB - radiansA) / 2;
        double halfLongitude = Math.toRadians(longitudeB - longitudeA) / 2;
        double h = Math.sin(halfLatitude) * Math.sin(halfLatitude)
                + Math.cos(radiansA) * Math.cos(radiansB) * Math.sin(halfLongitude) * Math.sin(halfLongitude);
        return 2 * EARTH_RADIUS_METRES * Math.asin(Math.min(1, Math.sqrt(h)));
    }
}
