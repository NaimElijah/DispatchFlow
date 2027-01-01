package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.LATITUDE;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.LONGITUDE;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.answeredWith;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.candidate;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.foundMetresOff;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.hebrewRow;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.row;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.unavailable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces;
import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Match;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Rate;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Spread;
import com.dispatchflow.orders.domain.MatchQuality;
import java.util.List;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/** The match-rate measurement's counting, on invented rows and answers (#175). */
class MatchRateTallyTest {

    private static final Offset<Double> A_CENTIMETRE = within(0.01);

    private static MatchRateTally tally(Measured... rows) {
        return new MatchRateTally(List.of(rows));
    }

    private static Match match(Measured row) {
        return (Match) row.answer();
    }

    @Test
    void GivenTwoPointsOneKilometreApart_WhenMeasuring_ThenTheDistanceIsAbout1000Metres() {
        double aKilometreNorth = LATITUDE + 0.0089932;

        assertThat(EsriCandidates.metresBetween(LATITUDE, LONGITUDE, aKilometreNorth, LONGITUDE))
                .isCloseTo(1_000, within(1.0));
        assertThat(match(foundMetresOff(hebrewRow("BS-901"), 1_000)).metresOff())
                .isCloseTo(1_000, within(1.0));
    }

    @Test
    void GivenTheSamePoint_WhenMeasuring_ThenTheDistanceIsZero() {
        assertThat(EsriCandidates.metresBetween(LATITUDE, LONGITUDE, LATITUDE, LONGITUDE))
                .isZero();
        assertThat(match(foundMetresOff(hebrewRow("BS-901"), 0)).metresOff()).isZero();
    }

    @Test
    void GivenThreeMatchesOfFour_WhenTallying_ThenTheRateIs75Percent() {
        MatchRateTally tally = tally(
                foundMetresOff(hebrewRow("BS-901"), 5),
                foundMetresOff(hebrewRow("BS-902"), 5),
                foundMetresOff(hebrewRow("BS-903"), 5),
                answeredWith(hebrewRow("BS-904")));

        assertThat(tally.mainGroup().rate()).isEqualTo(new Rate(3, 4));
        assertThat(tally.mainGroup().rate().percent()).hasValue(75);
    }

    @Test
    void GivenAnUnavailableAnswer_WhenTallying_ThenItIsCountedApartFromAMiss() {
        MatchRateTally tally = tally(
                foundMetresOff(hebrewRow("BS-901"), 5),
                answeredWith(hebrewRow("BS-902")),
                unavailable(hebrewRow("BS-903")));

        assertThat(tally.mainGroup().rate()).isEqualTo(new Rate(1, 2));
        assertThat(tally.mainGroup().missed()).extracting(row -> row.row().id()).containsExactly("BS-902");
        assertThat(tally.unavailable()).extracting(row -> row.row().id()).containsExactly("BS-903");
    }

    @Test
    void GivenRowsInTwoScripts_WhenTallying_ThenEachScriptHasItsOwnRate() {
        Row latin = row("BS-902-2", "Example Street 1, Example City", "latin");

        MatchRateTally tally = tally(
                foundMetresOff(hebrewRow("BS-901"), 5), foundMetresOff(hebrewRow("BS-902"), 5), answeredWith(latin));

        assertThat(tally.mainGroup().ofScript("he").rate()).isEqualTo(new Rate(2, 2));
        assertThat(tally.mainGroup().ofScript("latin").rate()).isEqualTo(new Rate(0, 1));
    }

    @Test
    void GivenAnswersOfThreeAddrTypes_WhenTallying_ThenEachTypeHasItsOwnCount() {
        MatchRateTally tally = tally(
                answeredWith(hebrewRow("BS-901"), candidate("PointAddress", 100, 2)),
                answeredWith(hebrewRow("BS-902"), candidate("PointAddress", 80, 4)),
                answeredWith(hebrewRow("BS-903"), candidate("StreetAddress", 95, 20)),
                answeredWith(hebrewRow("BS-904"), candidate("StreetName", 90, 400)));

        assertThat(tally.mainGroup().addrTypes()).containsOnlyKeys("PointAddress", "StreetAddress", "StreetName");
        assertThat(tally.mainGroup().addrTypes().get("PointAddress")).satisfies(type -> {
            assertThat(type.matches()).hasSize(2);
            assertThat(type.lowestScore()).isEqualTo(80);
            assertThat(type.medianScore()).isEqualTo(90);
            assertThat(type.distances().largest()).isCloseTo(4, A_CENTIMETRE);
        });
        assertThat(tally.mainGroup().addrTypes().get("StreetName").matches()).hasSize(1);
    }

    @Test
    void GivenElevenDistances_WhenSummarising_ThenThe90thPercentileRoundsItsRankUp() {
        List<Double> distances = List.of(110.0, 100.0, 90.0, 80.0, 70.0, 60.0, 50.0, 40.0, 30.0, 20.0, 10.0);

        assertThat(Spread.of(distances)).hasValue(new Spread(60, 100, 110));
    }

    @Test
    void GivenAnAnswerEastOfTheKnownLocation_WhenMeasuring_ThenItsLongitudeCounts() {
        EsriCandidate east = new EsriCandidate(LONGITUDE + 0.01, LATITUDE, 100, "PointAddress");

        // 0.01 degree is about 1,112 m on the equator, times cos 31.5°.
        assertThat(match(answeredWith(hebrewRow("BS-901"), east)).metresOff()).isCloseTo(948.1, within(0.5));
    }

    @Test
    void GivenTenDistances_WhenSummarising_ThenTheMedianAnd90thPercentileAreRight() {
        List<Double> shuffled = List.of(70.0, 10.0, 100.0, 40.0, 20.0, 90.0, 60.0, 30.0, 80.0, 50.0);

        assertThat(Spread.of(shuffled)).hasValue(new Spread(55, 90, 100));
    }

    @Test
    void GivenOneDistance_WhenSummarising_ThenItIsEveryFigure() {
        assertThat(Spread.of(List.of(7.0))).hasValue(new Spread(7, 7, 7));
    }

    @Test
    void GivenAnswersOfEachQuality_WhenTallying_ThenEachIsCountedByTheProductsOwnMapping() {
        MatchRateTally tally = tally(
                answeredWith(hebrewRow("BS-901"), candidate("PointAddress", 100, 0)),
                answeredWith(hebrewRow("BS-902"), candidate("PointAddress", 89, 0)),
                answeredWith(hebrewRow("BS-903"), candidate("StreetName", 100, 0)),
                answeredWith(
                        hebrewRow("BS-904"), candidate("PointAddress", 100, 0), candidate("PointAddress", 95, 101)));

        assertThat(tally.mainGroup().count(MatchQuality.EXACT)).isEqualTo(1);
        assertThat(tally.mainGroup().count(MatchQuality.PARTIAL)).isEqualTo(2);
        assertThat(tally.mainGroup().count(MatchQuality.AMBIGUOUS)).isEqualTo(1);
    }

    @Test
    void GivenTwoCandidatesInAnyOrder_WhenMeasuring_ThenTheBestScoreIsTheAnswerAndTheOtherItsRival() {
        Match match = match(answeredWith(
                hebrewRow("BS-901"), candidate("StreetName", 80, 500), candidate("PointAddress", 98.5, 20)));

        assertThat(match.addrType()).isEqualTo("PointAddress");
        assertThat(match.score()).isEqualTo(98.5);
        assertThat(match.metresOff()).isCloseTo(20, A_CENTIMETRE);
        assertThat(match.second()).hasValueSatisfying(second -> {
            assertThat(second.scoreGap()).isCloseTo(18.5, A_CENTIMETRE);
            assertThat(second.metresApart()).isCloseTo(480, A_CENTIMETRE);
        });
    }

    @Test
    void GivenARowWithNoHouseNumber_WhenTallying_ThenItStaysOutOfTheMainRateAndItsDistances() {
        Row noNumber = row("BS-902", "רחוב הדוגמה, עיר הדוגמה", "he");

        MatchRateTally tally = tally(foundMetresOff(hebrewRow("BS-901"), 5), foundMetresOff(noNumber, 700));

        assertThat(tally.mainGroup().rate()).isEqualTo(new Rate(1, 1));
        assertThat(tally.mainGroup().distances())
                .hasValueSatisfying(spread -> assertThat(spread.largest()).isCloseTo(5, A_CENTIMETRE));
        assertThat(tally.mainGroup().countBeyond(300)).isZero();
        assertThat(tally.withoutANumber().rows())
                .extracting(row -> row.row().id())
                .containsExactly("BS-902");
    }

    @Test
    void GivenAnArabicRow_WhenTallying_ThenItStaysOutOfTheMainRate() {
        Row arabic = row("BS-902-3", "شارع المثال 1, مدينة المثال", "ar");

        MatchRateTally tally = tally(foundMetresOff(hebrewRow("BS-901"), 5), answeredWith(arabic));

        assertThat(tally.mainGroup().rate()).isEqualTo(new Rate(1, 1));
        assertThat(tally.arabic().rate()).isEqualTo(new Rate(0, 1));
    }

    @Test
    void GivenArabicAnswers_WhenTallying_ThenOnlyAnExactOneFarFromTheKnownLocationIsBroughtToTheTeam() {
        String address = "شارع المثال 1, مدينة المثال";

        MatchRateTally tally = tally(
                answeredWith(row("BS-901-3", address, "ar"), candidate("PointAddress", 100, 101)),
                answeredWith(row("BS-902-3", address, "ar"), candidate("PointAddress", 100, 99)),
                answeredWith(row("BS-903-3", address, "ar"), candidate("StreetName", 100, 900)));

        assertThat(tally.arabic().exactButFar())
                .extracting(row -> row.row().id())
                .containsExactly("BS-901-3");
    }

    @Test
    void GivenDistancesEitherSideOfALimit_WhenCounting_ThenOnlyThoseBeyondItCount() {
        MatchRateTally tally = tally(
                foundMetresOff(hebrewRow("BS-901"), 99),
                foundMetresOff(hebrewRow("BS-902"), 101),
                foundMetresOff(hebrewRow("BS-903"), 301));

        assertThat(tally.mainGroup().countBeyond(100)).isEqualTo(2);
        assertThat(tally.mainGroup().countBeyond(300)).isEqualTo(1);
    }

    @Test
    void GivenAHouseReturnedTwiceAtOnePlace_WhenTallying_ThenItIsListedForMaxLocations() {
        MatchRateTally tally = tally(
                answeredWith(
                        hebrewRow("BS-901"), candidate("PointAddress", 100, 0), candidate("StreetAddress", 98, 30)),
                answeredWith(
                        hebrewRow("BS-902"), candidate("PointAddress", 100, 0), candidate("PointAddress", 98, 900)),
                answeredWith(hebrewRow("BS-903"), candidate("StreetName", 100, 0), candidate("StreetName", 98, 30)),
                foundMetresOff(hebrewRow("BS-904"), 0));

        assertThat(tally.houseTwiceAtOnePlace())
                .extracting(row -> row.row().id())
                .containsExactly("BS-901");
    }

    @Test
    void GivenNoAnswers_WhenTallying_ThenThereIsNoRateAndNoDistance() {
        MatchRateTally tally = tally();

        assertThat(tally.mainGroup().rate().percent()).isEmpty();
        assertThat(tally.mainGroup().distances()).isEmpty();
        assertThat(tally.mainGroup().addrTypes()).isEmpty();
    }

    /** The report's groups are read from the rows themselves, so the README's table and they must agree. */
    @Test
    void GivenTheCommittedList_WhenTallying_ThenTheGroupsAreTheOnesItsReadmeNames() {
        MatchRateTally tally = new MatchRateTally(
                PublicPlaces.read().stream().map(row -> foundMetresOff(row, 0)).toList());

        assertThat(ids(tally.withoutANumber())).containsExactly("BS-112", "BS-113", "BS-114", "BS-114-2");
        assertThat(tally.arabic().rows()).hasSize(20);
        assertThat(tally.mainGroup().rows()).hasSize(177 - 4 - 20);
        assertThat(tally.mainGroup().onePerPlace().rows()).hasSize(108);
        assertThat(ids(tally.spelledAnotherWay()))
                .containsExactly(
                        "BS-002-2",
                        "BS-010-2",
                        "BS-023-2",
                        "BS-028-2",
                        "BS-030-2",
                        "BS-032-2",
                        "BS-042-2",
                        "BS-060-2",
                        "BS-062-2");
        assertThat(ids(tally.keepingAGeresh()))
                .containsExactly("BS-003-2", "BS-004", "BS-007-2", "BS-014-2", "BS-023-3", "BS-061", "BS-078");
        assertThat(tally.all().rows()).hasSize(177);
    }

    private static List<String> ids(MatchRateTally.Group group) {
        return group.rows().stream().map(row -> row.row().id()).toList();
    }
}
