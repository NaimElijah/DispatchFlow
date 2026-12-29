package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Group;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Match;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Miss;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Rate;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Second;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Spread;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Unavailable;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.MatchQuality;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.stream.Collectors;

/**
 * Writes the match-rate report as Markdown (#175). Only the team may read it: Esri's agreement forbids
 * publishing its figures (ADR-200 decision 1), and it holds no point of Esri's.
 */
final class MatchRateReport {

    private static final String BLANK = "";

    private final List<String> lines = new ArrayList<>();

    private MatchRateReport() {}

    /**
     * Writes a run's report.
     *
     * @param day the date of the run
     * @param listCommit the commit that last changed the list
     * @param rowsInTheList how many rows the run was to ask; with fewer measured, it says it is incomplete
     * @param measured the rows asked, each with its answer
     * @return the report
     */
    static String of(LocalDate day, String listCommit, int rowsInTheList, List<Measured> measured) {
        MatchRateReport report = new MatchRateReport();
        MatchRateTally tally = new MatchRateTally(measured);
        report.heading(day, listCommit, rowsInTheList, measured.size());
        report.rates(tally);
        report.qualitiesAndTypes(tally.main());
        report.distances(tally.main());
        report.groupsApart(tally);
        report.maxLocations(tally);
        report.cautions();
        report.everyRow(measured);
        return String.join("\n", report.lines) + "\n";
    }

    private void heading(LocalDate day, String listCommit, int rowsInTheList, int asked) {
        add(
                "# Esri's match rate on Be'er Sheva's public places",
                BLANK,
                "**For the team only. Never publish a figure from here,** not even a total: not in the repository, an"
                        + " issue or a talk (ADR-200 decision 1).",
                BLANK,
                "- Run on: " + day,
                "- The list's commit: " + listCommit,
                "- Rows asked: " + asked + " of " + rowsInTheList);
        if (asked < rowsInTheList) {
            add(
                    BLANK,
                    "**INCOMPLETE: " + asked + " of " + rowsInTheList + " rows were asked.** The figures below cover"
                            + " only those.");
        }
    }

    private void rates(MatchRateTally tally) {
        Group main = tally.main();
        section("Match rate");
        add(
                "Over the Hebrew and Latin rows with a house number. Found means that Esri returned any candidate, so"
                        + " read it beside the qualities below.",
                BLANK);
        table("Rows", "Found", "Rate");
        rate("All", main.rate());
        rate("`he`", main.ofScript("he").rate());
        rate("`latin`", main.ofScript("latin").rate());
        rate("One Hebrew row per place", main.onePerPlace().rate());
        add(BLANK, "Not answered, and so in no rate: " + ids(tally.unavailable()), BLANK);
        add("Not found: " + ids(main.missed()));
    }

    private void qualitiesAndTypes(Group main) {
        section("Quality and answer type");
        add("Over the same rows as the match rate.", BLANK);
        table("Quality", "Rows");
        for (MatchQuality quality : MatchQuality.values()) {
            row(quality.name(), String.valueOf(main.count(quality)));
        }
        add(BLANK);
        table("`Addr_type`", "Rows", "Median score", "Lowest score", "Median m", "90th percentile m", "Largest m");
        main.addrTypes()
                .forEach((type, of) -> row(
                        type,
                        String.valueOf(of.matches().size()),
                        points(of.medianScore()),
                        points(of.lowestScore()),
                        metres(of.distances().median()),
                        metres(of.distances().ninetieth()),
                        metres(of.distances().largest())));
    }

    private void distances(Group main) {
        section("Distance from the known location");
        add("Over the same rows as the match rate.", BLANK);
        if (main.distances().isEmpty()) {
            add("No answer to measure.");
            return;
        }
        Spread spread = main.distances().get();
        table("Median m", "90th percentile m", "Largest m", "Beyond 100 m", "Beyond 300 m");
        row(
                metres(spread.median()),
                metres(spread.ninetieth()),
                metres(spread.largest()),
                String.valueOf(main.beyond(EsriCandidates.DIFFERENT_PLACES_METRES)),
                String.valueOf(main.beyond(Customer.FAR_FROM_ROAD_METRES)));
        add(BLANK, "`EXACT`, yet beyond 100 m: " + ids(main.exactButFar()));
    }

    private void groupsApart(MatchRateTally tally) {
        section("Rows with no house number");
        add("Their known location is one point of a long street, so a right answer can lie far from it.", BLANK);
        group(tally.withoutANumber());
        section("Arabic rows");
        add(
                "Too few for a rate of their own, and their spelling may differ from the street sign's.",
                BLANK,
                "**Bring to the team** (`EXACT`, yet beyond 100 m): "
                        + ids(tally.arabic().exactButFar()),
                BLANK);
        group(tally.arabic());
        section("Second Hebrew spellings (FR-140)");
        add("Compare each with its place's first row, whose ID has no last digit.", BLANK);
        group(tally.spelledAnotherWay());
        section("Rows that keep an apostrophe or a geresh (FR-398)");
        group(tally.keepingAGeresh());
    }

    private void maxLocations(MatchRateTally tally) {
        List<Measured> twice = tally.houseTwiceAtOnePlace();
        section("Is a house's other candidate at the same place?");
        add(
                twice.isEmpty()
                        ? "No row."
                        : "Yes, which is ADR-200's trigger to look at `maxLocations=2` again. A third candidate could"
                                + " change only a row whose gap below is 5 points or less: " + ids(twice));
    }

    private void cautions() {
        section("Before reading a threshold from this");
        add(
                "- Check the largest distances against the municipality's data first.",
                "- The Latin spellings are ours, so a miss there may be the spelling's fault.",
                "- BS-048, BS-081 and BS-090 carry a letter that the published addresses lack, so an answer with the"
                        + " plain number is not Esri's error.",
                "- Esri doesn't say who supplies its data for Israel. If it is the municipality, the distances look"
                        + " better than they are.",
                "- A changed threshold comes with a new ADR.");
    }

    private void everyRow(List<Measured> measured) {
        section("Every row");
        table("Row", "Found", "Quality", "`Addr_type`", "Score", "Gap to the second", "Metres apart", "Metres off");
        for (Measured each : measured) {
            String id = each.row().id();
            switch (each.answer()) {
                case Match match ->
                    row(
                            id,
                            "yes",
                            match.quality().name(),
                            match.addrType(),
                            points(match.score()),
                            match.second()
                                    .map(Second::scoreGap)
                                    .map(MatchRateReport::points)
                                    .orElse(BLANK),
                            match.second()
                                    .map(Second::metresApart)
                                    .map(MatchRateReport::metres)
                                    .orElse(BLANK),
                            metres(match.metresOff()));
                case Miss() -> row(id, "no", BLANK, BLANK, BLANK, BLANK, BLANK, BLANK);
                case Unavailable(String reason) ->
                    row(id, "unavailable: " + reason, BLANK, BLANK, BLANK, BLANK, BLANK, BLANK);
            }
        }
    }

    private void group(Group group) {
        Rate rate = group.rate();
        add("- Found: " + rate.matched() + " of " + rate.answered());
        add("- Not found: " + ids(group.missed()));
        add("- Found, but not `EXACT`: " + ids(group.flagged()));
    }

    private void rate(String name, Rate rate) {
        OptionalDouble percent = rate.percent();
        row(
                name,
                rate.matched() + " of " + rate.answered(),
                percent.isPresent() ? String.format(Locale.ROOT, "%.1f%%", percent.getAsDouble()) : "none answered");
    }

    private void section(String title) {
        add(BLANK, "## " + title, BLANK);
    }

    private void table(String... columns) {
        row(columns);
        add("|" + "---|".repeat(columns.length));
    }

    private void row(String... cells) {
        add(Arrays.stream(cells)
                .map(cell -> cell.isEmpty() ? " |" : " " + cell + " |")
                .collect(Collectors.joining("", "|", "")));
    }

    private void add(String... added) {
        lines.addAll(List.of(added));
    }

    private static String ids(List<Measured> rows) {
        return rows.isEmpty()
                ? "none."
                : rows.stream().map(row -> row.row().id()).collect(Collectors.joining(", ", "", "."));
    }

    /** Two decimals, so a score just under a threshold isn't printed as the threshold. */
    private static String points(double score) {
        return String.format(Locale.ROOT, "%.2f", score);
    }

    /** One decimal, for the same reason. */
    private static String metres(double metres) {
        return String.format(Locale.ROOT, "%.1f", metres);
    }
}
