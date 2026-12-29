package com.dispatchflow.orders.adapter.out.geocoding.esri;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces;
import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Measures Esri's match rate on the public places, by hand (#175, ADR-085, ADR-173).
 *
 * <p><b>Every row is a paid lookup on a team member's card</b>, 177 of them, so its name ends in
 * neither {@code Test} nor {@code IT}: Surefire and Failsafe pass it by, and {@code just check} and CI
 * never call Esri. It also needs the {@code real} mode and a key in the environment, and is skipped
 * without them. Run it once, from {@code src/backend/core} in Git Bash. This reads the key straight from
 * the {@code .env} that holds it, and the brackets keep both variables out of the shell once it ends:
 *
 * <pre>{@code
 * (export DISPATCHFLOW_GEOCODER_MODE=real
 *  export DISPATCHFLOW_ESRI_API_KEY="$(sed -n 's/^DISPATCHFLOW_ESRI_API_KEY=//p' ../../../infra/deploy/.env | tr -d '"\r')"
 *  mise exec -- ./mvnw -Dtest=EsriMatchRateMeasurement test)
 * }</pre>
 *
 * <p>It writes {@code data/results/geocoding/esri-<date>.md}, which git ignores, and rewrites it after
 * every answer, so a run cut short loses none. Its figures are for the team alone (ADR-200 decision
 * 1), so nothing of them is printed. It starts no Spring context and reads no cache: each row reaches
 * Esri, with the text the product would send.
 */
@EnabledIfEnvironmentVariable(named = "DISPATCHFLOW_GEOCODER_MODE", matches = "real")
@EnabledIfEnvironmentVariable(named = "DISPATCHFLOW_ESRI_API_KEY", matches = ".+")
class EsriMatchRateMeasurement {

    /** The report's folder, as reached from src/backend/core, where the tests run. */
    private static final Path REPORTS = Path.of("../../../data/results/geocoding");

    private static final String LIST_FILE = "src/test/resources" + PublicPlaces.LIST;

    private static final ZoneId ISRAEL = ZoneId.of("Asia/Jerusalem");

    @Test
    void GivenTheAddressList_WhenGeocodedByEsri_ThenTheReportIsWritten() throws IOException, InterruptedException {
        EsriProperties settings =
                new EsriProperties(EsriPropertiesTest.environment(Map.copyOf(System.getenv()), Map.of()));
        MatchRateRun.requireEsri(settings.baseUrl());
        String key =
                settings.apiKey().orElseThrow(() -> new IllegalStateException("DISPATCHFLOW_ESRI_API_KEY is blank"));
        assertThat(git("status", "--porcelain", "--", LIST_FILE))
                .as("uncommitted changes to the list, whose commit the report names")
                .isEmpty();
        String listCommit = git("log", "-1", "--format=%H", "--", LIST_FILE);
        LocalDate today = LocalDate.now(ISRAEL);
        Path report = Files.createDirectories(REPORTS).resolve("esri-" + today + ".md");
        assertThat(report)
                .as("today's report, already paid for: move it away before a second run")
                .doesNotExist();
        List<Row> rows = PublicPlaces.read();
        EsriClient esri = new EsriClient(settings.baseUrl(), key, settings.connectTimeout(), settings.readTimeout());

        List<Measured> measured = MatchRateRun.ask(
                esri, rows, soFar -> write(report, MatchRateReport.of(today, listCommit, rows.size(), soFar)));

        assertThat(measured.size())
                .as("rows asked; the run stops early when Esri stops answering, and the log says why")
                .isEqualTo(rows.size());
    }

    private static void write(Path report, String text) {
        try {
            Files.writeString(report, text, StandardCharsets.UTF_8);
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
