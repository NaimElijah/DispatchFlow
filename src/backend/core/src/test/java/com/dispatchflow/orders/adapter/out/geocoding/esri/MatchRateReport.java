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
        report.addHeading(day, listCommit, rowsInTheList, measured.size());
        report.addRates(tally);
        report.addQualitiesAndTypes(tally.mainGroup());
        report.addDistances(tally.mainGroup());
        report.addSeparateGroups(tally);
        report.addMaxLocations(tally);
        report.addCautions();
        report.addEveryRow(measured);
        return String.join("\n", report.lines) + "\n";
    }

    private void addHeading(LocalDate day, String listCommit, int rowsInTheList, int asked) {
        addLines(
                "# Esri's match rate on Be'er Sheva's public places",
                BLANK,
                "**For the team only. Never publish a figure from here,** not even a total: not in the repository, an"
                        + " issue or a talk (ADR-200 decision 1).",
                BLANK,
                "- Run on: " + day,
                "- The list's commit: " + listCommit,
                "- Rows asked: " + asked + " of " + rowsInTheList);
        if (asked < rowsInTheList) {
            addLines(
                    BLANK,
                    "**INCOMPLETE: " + asked + " of " + rowsInTheList + " rows were asked.** The figures below cover"
                            + " only those.");
        }
    }

    private void addRates(MatchRateTally tally) {
        Group main = tally.mainGroup();
        addSectionTitle("Match rate");
        addLines(
                "Over the Hebrew and Latin rows with a house number. Found means that Esri returned any candidate, so"
                        + " read it beside the qualities below.",
                BLANK);
        addTableHeader("Rows", "Found", "Rate");
        addRateRow("All", main.rate());
        addRateRow("`he`", main.ofScript("he").rate());
        addRateRow("`latin`", main.ofScript("latin").rate());
        addRateRow("One Hebrew row per place", main.onePerPlace().rate());
        addLines(BLANK, "Not answered, and so in no rate: " + ids(tally.unavailable()), BLANK);
        addLines("Not found: " + ids(main.missed()));
    }

    private void addQualitiesAndTypes(Group main) {
        addSectionTitle("Quality and answer type");
        addLines("Over the same rows as the match rate.", BLANK);
        addTableHeader("Quality", "Rows");
        for (MatchQuality quality : MatchQuality.values()) {
            addTableRow(quality.name(), String.valueOf(main.count(quality)));
        }
        addLines(BLANK);
        addTableHeader(
                "`Addr_type`", "Rows", "Median score", "Lowest score", "Median m", "90th percentile m", "Largest m");
        main.addrTypes()
                .forEach((type, of) -> addTableRow(
                        type,
                        String.valueOf(of.matches().size()),
                        formatScore(of.medianScore()),
                        formatScore(of.lowestScore()),
                        formatMetres(of.distances().median()),
                        formatMetres(of.distances().ninetieth()),
                        formatMetres(of.distances().largest())));
    }

    private void addDistances(Group main) {
        addSectionTitle("Distance from the known location");
        addLines("Over the same rows as the match rate.", BLANK);
        if (main.distances().isEmpty()) {
            addLines("No answer to measure.");
            return;
        }
        Spread spread = main.distances().get();
        addTableHeader("Median m", "90th percentile m", "Largest m", "Beyond 100 m", "Beyond 300 m");
        addTableRow(
                formatMetres(spread.median()),
                formatMetres(spread.ninetieth()),
                formatMetres(spread.largest()),
                String.valueOf(main.countBeyond(EsriCandidates.DIFFERENT_PLACES_METRES)),
                String.valueOf(main.countBeyond(Customer.FAR_FROM_ROAD_METRES)));
        addLines(BLANK, "`EXACT`, yet beyond 100 m: " + ids(main.exactButFar()));
    }

    private void addSeparateGroups(MatchRateTally tally) {
        addSectionTitle("Rows with no house number");
        addLines("Their known location is one point of a long street, so a right answer can lie far from it.", BLANK);
        addGroup(tally.withoutANumber());
        addSectionTitle("Arabic rows");
        addLines(
                "Too few for a rate of their own, and their spelling may differ from the street sign's.",
                BLANK,
                "**Bring to the team** (`EXACT`, yet beyond 100 m): "
                        + ids(tally.arabic().exactButFar()),
                BLANK);
        addGroup(tally.arabic());
        addSectionTitle("Second Hebrew spellings (FR-140)");
        addLines("Compare each with its place's first row, whose ID has no last digit.", BLANK);
        addGroup(tally.spelledAnotherWay());
        addSectionTitle("Rows that keep an apostrophe or a geresh (FR-398)");
        addGroup(tally.keepingAGeresh());
    }

    private void addMaxLocations(MatchRateTally tally) {
        List<Measured> twice = tally.houseTwiceAtOnePlace();
        addSectionTitle("Is a house's other candidate at the same place?");
        addLines(
                twice.isEmpty()
                        ? "No row."
                        : "Yes, which is ADR-200's trigger to look at `maxLocations=2` again. A third candidate could"
                                + " change only a row whose gap below is 5 points or less: " + ids(twice));
    }

    private void addCautions() {
        addSectionTitle("Before reading a threshold from this");
        addLines(
                "- Check the largest distances against the municipality's data first.",
                "- The Latin spellings are ours, so a miss there may be the spelling's fault.",
                "- BS-048, BS-081 and BS-090 carry a letter that the published addresses lack, so an answer with the"
                        + " plain number is not Esri's error.",
                "- Esri doesn't say who supplies its data for Israel. If it is the municipality, the distances look"
                        + " better than they are.",
                "- A changed threshold comes with a new ADR.");
    }

    private void addEveryRow(List<Measured> measured) {
        addSectionTitle("Every row");
        addTableHeader(
                "Row", "Found", "Quality", "`Addr_type`", "Score", "Gap to the second", "Metres apart", "Metres off");
        for (Measured each : measured) {
            String id = each.row().id();
            switch (each.answer()) {
                case Match match ->
                    addTableRow(
                            id,
                            "yes",
                            match.quality().name(),
                            match.addrType(),
                            formatScore(match.score()),
                            match.second()
                                    .map(Second::scoreGap)
                                    .map(MatchRateReport::formatScore)
                                    .orElse(BLANK),
                            match.second()
                                    .map(Second::metresApart)
                                    .map(MatchRateReport::formatMetres)
                                    .orElse(BLANK),
                            formatMetres(match.metresOff()));
                case Miss() -> addTableRow(id, "no", BLANK, BLANK, BLANK, BLANK, BLANK, BLANK);
                case Unavailable(String reason) ->
                    addTableRow(id, "unavailable: " + reason, BLANK, BLANK, BLANK, BLANK, BLANK, BLANK);
            }
        }
    }

    private void addGroup(Group group) {
        Rate rate = group.rate();
        addLines("- Found: " + rate.matched() + " of " + rate.answered());
        addLines("- Not found: " + ids(group.missed()));
        addLines("- Found, but not `EXACT`: " + ids(group.flagged()));
    }

    private void addRateRow(String name, Rate rate) {
        OptionalDouble percent = rate.percent();
        addTableRow(
                name,
                rate.matched() + " of " + rate.answered(),
                percent.isPresent() ? String.format(Locale.ROOT, "%.1f%%", percent.getAsDouble()) : "none answered");
    }

    private void addSectionTitle(String title) {
        addLines(BLANK, "## " + title, BLANK);
    }

    private void addTableHeader(String... columns) {
        addTableRow(columns);
        addLines("|" + "---|".repeat(columns.length));
    }

    private void addTableRow(String... cells) {
        addLines(Arrays.stream(cells)
                .map(cell -> cell.isEmpty() ? " |" : " " + cell + " |")
                .collect(Collectors.joining("", "|", "")));
    }

    private void addLines(String... added) {
        lines.addAll(List.of(added));
    }

    private static String ids(List<Measured> rows) {
        return rows.isEmpty()
                ? "none."
                : rows.stream().map(row -> row.row().id()).collect(Collectors.joining(", ", "", "."));
    }

    /** Two decimals, so a score just under a threshold isn't printed as the threshold. */
    private static String formatScore(double score) {
        return String.format(Locale.ROOT, "%.2f", score);
    }

    /** One decimal, for the same reason. */
    private static String formatMetres(double metres) {
        return String.format(Locale.ROOT, "%.1f", metres);
    }
}
