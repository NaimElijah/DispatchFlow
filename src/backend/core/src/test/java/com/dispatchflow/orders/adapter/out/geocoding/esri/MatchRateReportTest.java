package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.answeredWith;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.candidate;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.foundMetresOff;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.hebrewRow;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.row;
import static com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateRows.unavailable;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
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
        assertThat(report(1, foundMetresOff(hebrewRow("BS-901"), 5)))
                .contains("2027-01-03", COMMIT)
                .contains("Never publish")
                .doesNotContain("INCOMPLETE");
    }

    @Test
    void GivenMatches_WhenWritten_ThenTheMainRateAndEachScriptsAreGiven() {
        assertThat(report(
                        3,
                        foundMetresOff(hebrewRow("BS-901"), 5),
                        foundMetresOff(hebrewRow("BS-902"), 5),
                        answeredWith(row("BS-902-2", "Example Street 1, Example City", "latin"))))
                .contains("| All | 2 of 3 | 66.7% |")
                .contains("| `he` | 2 of 2 | 100.0% |")
                .contains("| `latin` | 0 of 1 | 0.0% |")
                .contains("| One Hebrew row per place | 2 of 2 | 100.0% |");
    }

    @Test
    void GivenAMatchAMissAndAFailure_WhenWritten_ThenEachRowHasItsLine() {
        assertThat(report(
                        3,
                        answeredWith(
                                hebrewRow("BS-901"),
                                candidate("PointAddress", 100, 12),
                                candidate("StreetName", 90.5, 212)),
                        answeredWith(hebrewRow("BS-902")),
                        unavailable(hebrewRow("BS-903"))))
                .contains("| BS-901 | yes | EXACT | PointAddress | 100.00 | 9.50 | 200.0 | 12.0 |")
                .contains("| BS-902 | no | | | | | | |")
                .contains("| BS-903 | unavailable: timeout | | | | | | |");
    }

    /** Each figure below differs once a row of another group is counted, or two columns change places. */
    @Test
    void GivenRowsOfEveryGroup_WhenWritten_ThenTheMainFiguresAndEachGroupHoldTheirOwnRowsAlone() {
        Row noNumber = row("BS-905", "רחוב הדוגמה, עיר הדוגמה", "he");
        String arabic = "شارع المثال 1, مدينة المثال";

        String report = report(
                9,
                answeredWith(hebrewRow("BS-901"), candidate("PointAddress", 100, 10)),
                answeredWith(hebrewRow("BS-902"), candidate("PointAddress", 98, 20)),
                answeredWith(hebrewRow("BS-903"), candidate("PointAddress", 91, 150)),
                answeredWith(hebrewRow("BS-904"), candidate("StreetName", 80, 400)),
                answeredWith(noNumber, candidate("StreetName", 70, 5_000)),
                answeredWith(row("BS-901-3", arabic, "ar"), candidate("PointAddress", 100, 6_000)),
                answeredWith(row("BS-902-3", arabic, "ar")),
                answeredWith(hebrewRow("BS-906")),
                unavailable(hebrewRow("BS-907")));

        assertThat(report)
                .contains("| All | 4 of 5 | 80.0% |")
                .contains("Not answered, and so in no rate: BS-907.\n\nNot found: BS-906.\n")
                .contains("| EXACT | 3 |", "| PARTIAL | 1 |", "| AMBIGUOUS | 0 |")
                .contains("| PointAddress | 3 | 98.00 | 91.00 | 20.0 | 150.0 | 150.0 |")
                .contains("| StreetName | 1 | 80.00 | 80.00 | 400.0 | 400.0 | 400.0 |")
                .contains("| Median m | 90th percentile m | Largest m | Beyond 100 m | Beyond 300 m |\n"
                        + "|---|---|---|---|---|\n"
                        + "| 85.0 | 400.0 | 400.0 | 2 | 1 |")
                .contains("`EXACT`, yet beyond 100 m: BS-903.")
                .contains("- Found: 1 of 1\n- Not found: none.\n- Found, but not `EXACT`: BS-905.")
                .contains("**Bring to the team** (`EXACT`, yet beyond 100 m): BS-901-3.")
                .contains("- Found: 1 of 2\n- Not found: BS-902-3.\n- Found, but not `EXACT`: none.");
    }

    /** The rows are what a later tuning reads again, so a value beside a threshold keeps its side of it. */
    @Test
    void GivenValuesJustBesideTheThresholds_WhenWritten_ThenTheyAreNotRoundedOntoThem() {
        assertThat(report(
                        1,
                        answeredWith(
                                hebrewRow("BS-901"),
                                candidate("PointAddress", 89.96, 100.4),
                                candidate("StreetName", 84.92, 600))))
                .contains("| 89.96 | 5.04 |")
                .contains("| 100.4 |");
    }

    /** Esri's points stay out of the report (ADR-200). */
    @Test
    void GivenMatches_WhenWritten_ThenNoCoordinateIsInTheReport() {
        assertThat(report(1, foundMetresOff(hebrewRow("BS-901"), 5))).doesNotContain("31.5", "34.5");
    }

    @Test
    void GivenARunThatStoppedEarly_WhenWritten_ThenItSaysItIsIncomplete() {
        assertThat(report(177, foundMetresOff(hebrewRow("BS-901"), 5))).contains("INCOMPLETE: 1 of 177 rows");
    }

    @Test
    void GivenNothingWasFound_WhenWritten_ThenTheReportIsWrittenWithoutFigures() {
        assertThat(report(1, answeredWith(hebrewRow("BS-901"))))
                .contains("| All | 0 of 1 | 0.0% |")
                .contains("No answer to measure.");
        assertThat(report(1, unavailable(hebrewRow("BS-901")))).contains("| All | 0 of 0 | none answered |");
    }

    @Test
    void GivenAHouseReturnedTwiceAtOnePlace_WhenWritten_ThenItNamesTheRowForMaxLocations() {
        assertThat(report(
                        1,
                        answeredWith(
                                hebrewRow("BS-901"),
                                candidate("PointAddress", 100, 0),
                                candidate("PointAddress", 98, 30))))
                .contains("ADR-200's trigger to look at `maxLocations=2` again", "5 points or less: BS-901.");
        assertThat(report(1, foundMetresOff(hebrewRow("BS-901"), 5))).contains("No row.");
    }
}
