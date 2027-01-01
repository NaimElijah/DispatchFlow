package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.domain.MatchQuality;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Counts how well Esri placed the public places (#175). It does no I/O, and keeps no point of
 * Esri's: only an answer's quality, type, score and distances (ADR-200).
 *
 * <p>Two groups stay out of {@link #mainGroup()}, and so out of the main rate, its distances and
 * its counts by quality and answer type: the rows with no house number, whose known location is one
 * point of a long street, and the Arabic rows, too few for a rate of their own.
 */
final class MatchRateTally {

    private static final String ARABIC = "ar";
    private static final int PERCENT = 100;
    private static final int NINETIETH = 90;

    private final Group all;

    /**
     * Tallies the rows asked so far.
     *
     * @param rows each row with its answer
     */
    MatchRateTally(List<Measured> rows) {
        this.all = new Group(rows);
    }

    /** What came back for one row. */
    sealed interface Answer {}

    /**
     * Esri found the address.
     *
     * @param quality the product's own reading of the answer (ADR-173 decision 2)
     * @param addrType the best candidate's {@code Addr_type}
     * @param score the best candidate's score
     * @param metresOff how far the best candidate lies from the known location
     * @param second the other candidate against the best one, or empty when there was one alone
     */
    record Match(MatchQuality quality, String addrType, double score, double metresOff, Optional<Second> second)
            implements Answer {}

    /** Esri answered, and found nothing. */
    record Miss() implements Answer {}

    /**
     * Esri gave no answer that can be read, which says nothing of the address.
     *
     * @param reason the client's reason, which holds no address and no key
     */
    record Unavailable(String reason) implements Answer {}

    /**
     * The second candidate against the best one, which ADR-173's gap and ADR-200's distance are tuned by.
     *
     * @param scoreGap the points it scored less
     * @param metresApart how far apart the two lie
     */
    record Second(double scoreGap, double metresApart) {}

    /**
     * One row of the list with its answer.
     *
     * @param row the row
     * @param answer what came back for it
     */
    record Measured(Row row, Answer answer) {

        /** Reads a row's candidates, in any order, as the product maps them. */
        static Measured of(Row row, List<EsriCandidate> candidates) {
            return new Measured(
                    row,
                    EsriCandidates.toProviderAnswer(candidates)
                            .<Answer>map(
                                    mapped -> buildMatch(row, mapped.match().quality(), candidates))
                            .orElseGet(Miss::new));
        }

        private static Match buildMatch(Row row, MatchQuality quality, List<EsriCandidate> candidates) {
            List<EsriCandidate> ranked = EsriCandidates.sortBestFirst(candidates);
            EsriCandidate top = ranked.getFirst();
            double metresOff = EsriCandidates.metresBetween(
                    row.location().latitude(), row.location().longitude(), top.latitude(), top.longitude());
            Optional<Second> second = ranked.stream()
                    .skip(1)
                    .findFirst()
                    .map(other -> new Second(top.score() - other.score(), EsriCandidates.metresBetween(top, other)));
            return new Match(quality, top.addrType(), top.score(), metresOff, second);
        }

        /** The match, or empty for a miss and for no answer. */
        Optional<Match> match() {
            return answer instanceof Match match ? Optional.of(match) : Optional.empty();
        }
    }

    /**
     * How many of the answered rows were found.
     *
     * @param matched the rows found
     * @param answered the rows found or missed; one Esri didn't answer is in neither
     */
    record Rate(int matched, int answered) {

        /** The rate in percent, or empty when nothing was answered. */
        OptionalDouble percent() {
            return answered == 0 ? OptionalDouble.empty() : OptionalDouble.of((double) PERCENT * matched / answered);
        }
    }

    /**
     * How far a group's answers lie from the known locations, in metres.
     *
     * @param median the middle distance, or the mean of the middle two
     * @param ninetieth the 90th percentile by nearest rank: at least 90% lie this close
     * @param largest the largest distance
     */
    record Spread(double median, double ninetieth, double largest) {

        /** Summarises distances given in any order, or empty when there is none. */
        static Optional<Spread> of(List<Double> distances) {
            if (distances.isEmpty()) {
                return Optional.empty();
            }
            List<Double> sorted = distances.stream().sorted().toList();
            int rank = Math.ceilDiv(NINETIETH * sorted.size(), PERCENT);
            return Optional.of(new Spread(medianOf(sorted), sorted.get(rank - 1), sorted.getLast()));
        }
    }

    /**
     * The answers of one of Esri's types.
     *
     * @param matches the answers, at least one
     * @param medianScore their median score
     * @param lowestScore their lowest score
     * @param distances how far they lie from the known locations
     */
    record AddrTypeTally(List<Match> matches, double medianScore, double lowestScore, Spread distances) {

        private static AddrTypeTally of(List<Match> matches) {
            List<Double> scores = matches.stream().map(Match::score).sorted().toList();
            Spread distances =
                    Spread.of(matches.stream().map(Match::metresOff).toList()).orElseThrow();
            return new AddrTypeTally(matches, medianOf(scores), scores.getFirst(), distances);
        }
    }

    /**
     * Some of the rows, counted together.
     *
     * @param rows the rows, in the list's order
     */
    record Group(List<Measured> rows) {

        private Group only(Predicate<Measured> wanted) {
            return new Group(rows.stream().filter(wanted).toList());
        }

        Group ofScript(String script) {
            return only(row -> row.row().script().equals(script));
        }

        /** One Hebrew row of each place, so a place written in three ways counts once. */
        Group onePerPlace() {
            return only(row -> row.row().isFirstOfItsPlace());
        }

        List<Match> matches() {
            return rows.stream().flatMap(row -> row.match().stream()).toList();
        }

        List<Measured> missed() {
            return only(row -> row.answer() instanceof Miss).rows();
        }

        /** The rows found, but not as {@code EXACT}: a dispatcher would see each flagged (FR-63). */
        List<Measured> flagged() {
            return only(row -> row.match()
                            .filter(match -> match.quality() != MatchQuality.EXACT)
                            .isPresent())
                    .rows();
        }

        Rate rate() {
            int matched = matches().size();
            return new Rate(matched, matched + missed().size());
        }

        int count(MatchQuality quality) {
            return Math.toIntExact(matches().stream()
                    .filter(match -> match.quality() == quality)
                    .count());
        }

        /** The answers by Esri's own type, in alphabetical order. */
        Map<String, AddrTypeTally> addrTypes() {
            return matches().stream()
                    .collect(Collectors.groupingBy(
                            Match::addrType,
                            TreeMap::new,
                            Collectors.collectingAndThen(Collectors.toList(), AddrTypeTally::of)));
        }

        Optional<Spread> distances() {
            return Spread.of(matches().stream().map(Match::metresOff).toList());
        }

        int countBeyond(double metres) {
            return Math.toIntExact(matches().stream()
                    .filter(match -> match.metresOff() > metres)
                    .count());
        }

        /**
         * The rows whose match raises no flag although the answer is another place: {@code EXACT}, and
         * further off than two candidates may be and still be one place.
         */
        List<Measured> exactButFar() {
            return only(row -> row.match()
                            .filter(match -> match.quality() == MatchQuality.EXACT
                                    && match.metresOff() > EsriCandidates.DIFFERENT_PLACES_METRES)
                            .isPresent())
                    .rows();
        }
    }

    Group all() {
        return all;
    }

    /** The Hebrew and Latin rows with a house number, which the main rate and distances are over. */
    Group mainGroup() {
        return all.only(row -> row.row().namesAHouse() && !row.row().script().equals(ARABIC));
    }

    Group withoutANumber() {
        return all.only(row -> !row.row().namesAHouse());
    }

    Group arabic() {
        return all.ofScript(ARABIC);
    }

    /** The second Hebrew spellings, which show whether FR-140 needs more than FR-398 does. */
    Group spelledAnotherWay() {
        return all.only(row -> row.row().isSpelledAnotherWay());
    }

    /** The rows whose apostrophe or geresh normalization keeps, ending the word there (FR-398). */
    Group keepingAGeresh() {
        return all.only(row -> row.row().keepsAGeresh());
    }

    List<Measured> unavailable() {
        return all.only(row -> row.answer() instanceof Unavailable).rows();
    }

    /**
     * The rows whose best candidate is a house and whose other one is at the same place, so a third at
     * another place would have gone unseen (ADR-200 decision 3).
     */
    List<Measured> houseTwiceAtOnePlace() {
        return all.only(row -> row.match()
                        .filter(match -> EsriCandidates.HOUSE_LEVEL.contains(match.addrType()))
                        .flatMap(Match::second)
                        .filter(second -> second.metresApart() <= EsriCandidates.DIFFERENT_PLACES_METRES)
                        .isPresent())
                .rows();
    }

    private static double medianOf(List<Double> sorted) {
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
    }
}
