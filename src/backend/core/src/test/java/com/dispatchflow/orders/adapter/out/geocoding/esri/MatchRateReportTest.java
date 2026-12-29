package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.answered;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.candidate;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.found;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.hebrew;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.row;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.unavailable;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The match-rate report's text, on invented rows and answers (#175). */
class MatchRateReportTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 3);
    private static final String COMMIT = "0123456789abcdef";

    private static String report(int asked, Measured... rows) {
        return MatchRateReport.of(DAY, COMMIT, asked, List.of(rows));
    }

    @Test
    void GivenARun_WhenWritten_ThenItNamesItsDateItsListAndThatItIsPrivate() {
        assertThat(report(1, found(hebrew("BS-901"), 5)))
                .contains("2027-01-03", COMMIT)
                .contains("Never publish")
                .doesNotContain("INCOMPLETE");
    }

    @Test
    void GivenMatches_WhenWritten_ThenTheMainRateAndEachScriptsAreGiven() {
        assertThat(report(
                        3,
                        found(hebrew("BS-901"), 5),
                        found(hebrew("BS-902"), 5),
                        answered(row("BS-902-2", "Example Street 1, Example City", "latin"))))
                .contains("| All | 2 of 3 | 66.7% |")
                .contains("| `he` | 2 of 2 | 100.0% |")
                .contains("| `latin` | 0 of 1 | 0.0% |")
                .contains("| One Hebrew row per place | 2 of 2 | 100.0% |");
    }

    @Test
    void GivenAMatchAMissAndAFailure_WhenWritten_ThenEachRowHasItsLine() {
        assertThat(report(
                        3,
                        answered(
                                hebrew("BS-901"),
                                candidate("PointAddress", 100, 12),
                                candidate("StreetName", 90.5, 212)),
                        answered(hebrew("BS-902")),
                        unavailable(hebrew("BS-903"))))
                .contains("| BS-901 | yes | EXACT | PointAddress | 100.0 | 9.5 | 200 | 12 |")
                .contains("| BS-902 | no | | | | | | |")
                .contains("| BS-903 | unavailable: timeout | | | | | | |");
    }

    /** Esri's points stay out of the report (ADR-200). */
    @Test
    void GivenMatches_WhenWritten_ThenNoCoordinateIsInTheReport() {
        assertThat(report(1, found(hebrew("BS-901"), 5))).doesNotContain("31.5", "34.5");
    }

    @Test
    void GivenARunThatStoppedEarly_WhenWritten_ThenItSaysItIsIncomplete() {
        assertThat(report(177, found(hebrew("BS-901"), 5))).contains("INCOMPLETE: 1 of 177 rows");
    }

    @Test
    void GivenNothingWasFound_WhenWritten_ThenTheReportIsWrittenWithoutFigures() {
        assertThat(report(1, answered(hebrew("BS-901"))))
                .contains("| All | 0 of 1 | 0.0% |")
                .contains("No answer to measure.");
        assertThat(report(1, unavailable(hebrew("BS-901")))).contains("| All | 0 of 0 | none answered |");
    }

    @Test
    void GivenAHouseReturnedTwiceAtOnePlace_WhenWritten_ThenItReopensMaxLocations() {
        assertThat(report(
                        1,
                        answered(
                                hebrew("BS-901"),
                                candidate("PointAddress", 100, 0),
                                candidate("PointAddress", 98, 30))))
                .contains("Yes, which reopens `maxLocations=2` (ADR-200): BS-901.");
        assertThat(report(1, found(hebrew("BS-901"), 5))).contains("No row.");
    }
}
