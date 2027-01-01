package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces;
import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.shared.IsraelDateTime;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Measures Esri's match rate on the public places, by hand (ADR-085, ADR-173).
 *
 * <p><b>Every row is a paid lookup on a team member's card</b>, 177 of them, so this class's name
 * ends in neither {@code Test} nor {@code IT}: Surefire and Failsafe pass it by, and
 * {@code just check} and CI never call Esri. It also needs the {@code real} mode, a key, and
 * {@code DISPATCHFLOW_ESRI_MEASUREMENT} set to {@code paid}, which nothing else reads, so a shell
 * set up for another check by hand can't start it. It is skipped without them. Before the first
 * lookup it refuses a server other than Esri's over https, a key with a character no key has, a
 * list with uncommitted changes, and a folder that already holds a report. It stops after 5 rows in
 * a row go unanswered.
 *
 * <p>Run it once, from {@code src/backend/core} in Git Bash. This reads the key straight from the {@code
 * .env} that holds it, and the brackets keep the variables out of the shell once it ends:
 *
 * <pre>{@code
 * (export DISPATCHFLOW_ESRI_MEASUREMENT=paid
 *  export DISPATCHFLOW_GEOCODER_MODE=real
 *  export DISPATCHFLOW_ESRI_API_KEY="$(sed -n 's/^DISPATCHFLOW_ESRI_API_KEY=//p' ../../../infra/deploy/.env | tail -n 1 | tr -d '"\r')"
 *  mise exec -- ./mvnw -Dtest=EsriMatchRateMeasurement test)
 * }</pre>
 *
 * <p>It writes {@code data/results/geocoding/esri-<date>.md}, which git ignores, and rewrites it after
 * every answer, so a run cut short loses none. Its figures are for the team alone (ADR-200 decision
 * 1), so nothing of them is printed. It starts no Spring context and reads no cache: each row reaches
 * Esri, with the text the product would send.
 */
@EnabledIfEnvironmentVariable(named = "DISPATCHFLOW_GEOCODER_MODE", matches = "real")
// (?s): JUnit prints a value that doesn't match, so only an empty one may fail to.
@EnabledIfEnvironmentVariable(named = "DISPATCHFLOW_ESRI_API_KEY", matches = "(?s).+")
@EnabledIfEnvironmentVariable(named = "DISPATCHFLOW_ESRI_MEASUREMENT", matches = "paid")
class EsriMatchRateMeasurement {

    /** The report's folder, as reached from src/backend/core, where the tests run. */
    private static final Path REPORTS = Path.of("../../../data/results/geocoding");

    private static final String LIST_FILE = "src/test/resources" + PublicPlaces.LIST;

    @Test
    void GivenTheAddressList_WhenGeocodedByEsri_ThenTheReportIsWritten() throws IOException, InterruptedException {
        EsriProperties settings =
                new EsriProperties(EsriPropertiesTest.environment(Map.copyOf(System.getenv()), Map.of()));
        MatchRateRun.requireEsri(settings.baseUrl());
        String key =
                settings.apiKey().orElseThrow(() -> new IllegalStateException("DISPATCHFLOW_ESRI_API_KEY is blank"));
        MatchRateRun.requireUsableKey(key);
        assertThat(git("status", "--porcelain", "--", LIST_FILE))
                .as("uncommitted changes to the list, whose commit the report names")
                .isEmpty();
        String listCommit = git("log", "-1", "--format=%H", "--", LIST_FILE);
        assertThat(listCommit)
                .as("the list's commit: run this from src/backend/core")
                .isNotEmpty();
        MatchRateRun.requireNoReport(Files.createDirectories(REPORTS));
        LocalDate today = LocalDate.now(IsraelDateTime.ZONE);
        Path report = REPORTS.resolve(MatchRateRun.REPORT_PREFIX + today + ".md");
        List<Row> rows = PublicPlaces.read();
        EsriClient esri = new EsriClient(settings.baseUrl(), key, settings.connectTimeout(), settings.readTimeout());

        List<Measured> measured = MatchRateRun.ask(
                esri, rows, soFar -> write(report, MatchRateReport.of(today, listCommit, rows.size(), soFar)));

        assertThat(measured.size())
                .as("rows asked; the run stops early when Esri stops answering, and the log says why")
                .isEqualTo(rows.size());
    }

    /**
     * Writes the new report beside the old one and then replaces it, so a run stopped while it
     * writes keeps the last whole one.
     */
    private static void write(Path report, String text) {
        try {
            Path next = report.resolveSibling(report.getFileName() + ".next");
            Files.writeString(next, text, StandardCharsets.UTF_8);
            Files.move(next, report, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }

    private static String git(String... arguments) throws IOException, InterruptedException {
        ProcessBuilder command = new ProcessBuilder("git");
        command.command().addAll(List.of(arguments));
        Process process = command.redirectError(ProcessBuilder.Redirect.INHERIT).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("git's exit code").isZero();
        return output.strip();
    }
}
