package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.shared.GeoPoint;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Hand-written candidates with invented points, in the shape #342 recorded; never Esri's own answers (ADR-200). */
class EsriCandidatesTest {

    /** An invented point in the Negev, and one about 2 km east of it. */
    private static final double LONGITUDE = 34.5;

    private static final double LATITUDE = 31.5;
    private static final double TWO_KM_EAST = LONGITUDE + 0.021;

    /** About 20 metres north: the same building, as far as the mapping is concerned. */
    private static final double TWENTY_METRES_NORTH = LATITUDE + 0.00018;

    private static EsriCandidate candidate(String addrType, double score) {
        return new EsriCandidate(LONGITUDE, LATITUDE, score, addrType);
    }

    private static ProviderAnswer answerFor(EsriCandidate... candidates) {
        return EsriCandidates.toProviderAnswer(List.of(candidates)).orElseThrow();
    }

    @Test
    void GivenAPointAddressScoring100_WhenMapped_ThenTheMatchIsExact() {
        ProviderAnswer answer = answerFor(candidate("PointAddress", 100));

        assertThat(answer.match().quality()).isEqualTo(MatchQuality.EXACT);
        assertThat(answer.answerType()).isEqualTo("PointAddress");
        assertThat(answer.answerScore()).isEqualTo(100.0);
    }

    @Test
    void GivenAnInterpolatedStreetAddressScoring95_WhenMapped_ThenTheMatchIsExact() {
        assertThat(answerFor(candidate("StreetAddressExt", 95)).match().quality())
                .isEqualTo(MatchQuality.EXACT);
        assertThat(answerFor(candidate("StreetAddress", 95)).match().quality()).isEqualTo(MatchQuality.EXACT);
    }

    @Test
    void GivenAPointAddressScoringExactly90_WhenMapped_ThenTheMatchIsExact() {
        assertThat(answerFor(candidate("PointAddress", 90)).match().quality()).isEqualTo(MatchQuality.EXACT);
    }

    @Test
    void GivenAPointAddressScoring85_WhenMapped_ThenTheMatchIsPartialWithEsrisLocation() {
        ProviderAnswer answer = answerFor(candidate("PointAddress", 85));

        assertThat(answer.match().quality()).isEqualTo(MatchQuality.PARTIAL);
        assertThat(answer.match().coordinates()).isEqualTo(GeoPoint.of(LATITUDE, LONGITUDE));
    }

    @Test
    void GivenAStreetNameMatch_WhenMapped_ThenTheMatchIsPartial() {
        assertThat(answerFor(candidate("StreetName", 98.5)).match().quality()).isEqualTo(MatchQuality.PARTIAL);
    }

    @Test
    void GivenALocalityScoring73_WhenMapped_ThenTheMatchIsPartialNotEmpty() {
        Optional<ProviderAnswer> answer = EsriCandidates.toProviderAnswer(List.of(candidate("Locality", 73)));

        assertThat(answer).map(found -> found.match().quality()).contains(MatchQuality.PARTIAL);
    }

    @Test
    void GivenAnAddrTypeTheTableDoesntName_WhenMapped_ThenTheMatchIsPartial() {
        assertThat(answerFor(candidate("POI", 100)).match().quality()).isEqualTo(MatchQuality.PARTIAL);
        assertThat(answerFor(candidate("Subaddress", 100)).match().quality()).isEqualTo(MatchQuality.PARTIAL);
    }

    @Test
    void GivenTwoCandidatesWithin5PointsAtDifferentPlaces_WhenMapped_ThenTheMatchIsAmbiguous() {
        EsriCandidate top = new EsriCandidate(LONGITUDE, LATITUDE, 97, "PointAddress");
        EsriCandidate second = new EsriCandidate(TWO_KM_EAST, LATITUDE, 93, "PointAddress");

        ProviderAnswer answer = answerFor(second, top);

        assertThat(answer.match().quality()).isEqualTo(MatchQuality.AMBIGUOUS);
        assertThat(answer.match().coordinates()).isEqualTo(GeoPoint.of(LATITUDE, LONGITUDE));
        assertThat(answer.answerScore()).isEqualTo(97.0);
    }

    @Test
    void GivenTwoLocalitiesWithEqualScoresInDifferentTowns_WhenMapped_ThenTheMatchIsAmbiguous() {
        EsriCandidate one = new EsriCandidate(LONGITUDE, LATITUDE, 100, "Locality");
        EsriCandidate other = new EsriCandidate(TWO_KM_EAST, LATITUDE, 100, "Locality");

        assertThat(answerFor(one, other).match().quality()).isEqualTo(MatchQuality.AMBIGUOUS);
    }

    @Test
    void GivenTwoEqualPointAddressesAtOnePlace_WhenMapped_ThenTheMatchIsExact() {
        EsriCandidate one = new EsriCandidate(LONGITUDE, LATITUDE, 100, "PointAddress");
        EsriCandidate same = new EsriCandidate(LONGITUDE, TWENTY_METRES_NORTH, 100, "PointAddress");

        assertThat(answerFor(one, same).match().quality()).isEqualTo(MatchQuality.EXACT);
    }

    @Test
    void GivenASecondCandidateMoreThan5PointsBehind_WhenMapped_ThenTheTopOneIsAClearWinner() {
        EsriCandidate top = new EsriCandidate(LONGITUDE, LATITUDE, 99, "PointAddress");
        EsriCandidate far = new EsriCandidate(TWO_KM_EAST, LATITUDE, 93.9, "PointAddress");

        assertThat(answerFor(top, far).match().quality()).isEqualTo(MatchQuality.EXACT);
    }

    @Test
    void GivenNoCandidate_WhenMapped_ThenTheAnswerIsEmpty() {
        assertThat(EsriCandidates.toProviderAnswer(List.of())).isEmpty();
    }

    @Test
    void GivenACandidate_WhenMapped_ThenLatitudeAndLongitudeAreNotSwapped() {
        GeoPoint at = answerFor(new EsriCandidate(34.79, 31.25, 100, "PointAddress"))
                .match()
                .coordinates();

        assertThat(at.latitude()).isEqualTo(31.25);
        assertThat(at.longitude()).isEqualTo(34.79);
    }

    @Test
    void GivenACandidateOutOfRange_WhenMapped_ThenTheGeocoderIsUnavailable() {
        assertThatThrownBy(() ->
                        EsriCandidates.toProviderAnswer(List.of(new EsriCandidate(181, 31.5, 100, "PointAddress"))))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage("unreadable answer");
    }

    @Test
    void GivenTwoPointsAKnownDistanceApart_WhenMeasured_ThenTheDistanceIsRight() {
        EsriCandidate a = new EsriCandidate(0, 0, 100, "PointAddress");
        EsriCandidate b = new EsriCandidate(0, 1, 100, "PointAddress");

        // One degree of latitude is about 111.2 km on the mean sphere.
        assertThat(EsriCandidates.metresBetween(a, b)).isBetween(111_100.0, 111_300.0);
    }

    /** Degrees of latitude per metre, on the mean sphere the mapping measures with. */
    private static final double DEGREES_PER_METRE = 1 / 111_195.0;

    @Test
    void GivenTwoCandidatesExactly5PointsApartAtDifferentPlaces_WhenMapped_ThenTheMatchIsAmbiguous() {
        assertThat(answerFor(
                                candidate("PointAddress", 100),
                                new EsriCandidate(TWO_KM_EAST, LATITUDE, 95, "PointAddress"))
                        .match()
                        .quality())
                .isEqualTo(MatchQuality.AMBIGUOUS);
    }

    @Test
    void GivenEqualScores150MetresApart_WhenMapped_ThenTheMatchIsAmbiguous() {
        double north = LATITUDE + 150 * DEGREES_PER_METRE;

        assertThat(answerFor(candidate("PointAddress", 98), new EsriCandidate(LONGITUDE, north, 98, "PointAddress"))
                        .match()
                        .quality())
                .isEqualTo(MatchQuality.AMBIGUOUS);
    }

    @Test
    void GivenEqualScores80MetresApart_WhenMapped_ThenTheMatchIsExact() {
        double north = LATITUDE + 80 * DEGREES_PER_METRE;

        assertThat(answerFor(candidate("PointAddress", 98), new EsriCandidate(LONGITUDE, north, 98, "PointAddress"))
                        .match()
                        .quality())
                .isEqualTo(MatchQuality.EXACT);
    }

    @Test
    void GivenAPointAddressScoring89Point9_WhenMapped_ThenTheMatchIsPartial() {
        assertThat(answerFor(candidate("PointAddress", 89.9)).match().quality()).isEqualTo(MatchQuality.PARTIAL);
    }

    @Test
    void GivenTwoPointsOneDegreeOfLongitudeApartAtLatitude31_WhenMeasured_ThenTheDistanceShrinksWithTheLatitude() {
        EsriCandidate a = new EsriCandidate(34, 31, 100, "PointAddress");
        EsriCandidate b = new EsriCandidate(35, 31, 100, "PointAddress");

        // 111.2 km times cos 31°, about 95.3 km: a meridian alone would miss the cosine.
        assertThat(EsriCandidates.metresBetween(a, b)).isBetween(95_200.0, 95_400.0);
    }

    @Test
    void GivenACandidate_WhenPrinted_ThenItsPointIsHidden() {
        assertThat(new EsriCandidate(34.5678, 31.2345, 99, "PointAddress").toString())
                .isEqualTo("EsriCandidate[redacted]")
                .doesNotContain("34.5678")
                .doesNotContain("31.2345");
    }
}
