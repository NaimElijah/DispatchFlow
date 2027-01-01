package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.adapter.out.geocoding.PublicPlaces.Row;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Measured;
import com.dispatchflow.orders.adapter.out.geocoding.esri.MatchRateTally.Unavailable;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Asks Esri for each row of the list, once and one at a time. It never retries: each lookup is
 * paid.
 */
final class MatchRateRun {

    /** Esri's geocoding host, the only one whose answers this measures (ADR-173 decision 1). */
    private static final String ESRI_HOST = "geocode-api.arcgis.com";

    /** How many rows in a row may go unanswered before the run stops, as they all would with a bad key. */
    private static final int MOST_FAILURES_IN_A_ROW = 5;

    /** What the name of every report starts with. */
    static final String REPORT_PREFIX = "esri-";

    private MatchRateRun() {}

    /**
     * Refuses any server but Esri's own, over https, so the fake's answers are never reported as
     * Esri's and the key goes nowhere else.
     *
     * @param baseUrl the server the client would call
     * @throws IllegalStateException when it is another one
     */
    static void requireEsri(URI baseUrl) {
        if (!"https".equals(baseUrl.getScheme()) || !ESRI_HOST.equals(baseUrl.getHost())) {
            throw new IllegalStateException("The measurement calls Esri's own server alone, but "
                    + EsriProperties.BASE_URL + " (DISPATCHFLOW_ESRI_BASEURL) names another");
        }
    }

    /**
     * Refuses a key that can't go in a header. The JDK would refuse it too, and quote it in its message.
     *
     * @param key the key
     * @throws IllegalStateException when it holds anything but visible ASCII, such as a hidden
     *     direction mark; the message names the variable, never the key
     */
    static void requireUsableKey(String key) {
        if (!key.chars().allMatch(character -> character > ' ' && character < 0x7F)) {
            throw new IllegalStateException("DISPATCHFLOW_ESRI_API_KEY holds a character that no key has");
        }
    }

    /**
     * Refuses to start while a report of any date is there, since its answers are already paid for.
     *
     * @param folder where the reports are written
     * @throws IllegalStateException when it holds one
     * @throws IOException when it can't be read
     */
    static void requireNoReport(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            if (files.anyMatch(file -> file.getFileName().toString().startsWith(REPORT_PREFIX))) {
                throw new IllegalStateException(
                        folder + " holds a report that is already paid for: move it away before another run");
            }
        }
    }

    /**
     * Asks for the rows in order, and stops early once {@value #MOST_FAILURES_IN_A_ROW} in a row go
     * unanswered.
     *
     * @param esri the client to ask
     * @param rows the rows
     * @param soFar given every row measured so far after each answer, so a run cut short loses none
     * @return the rows asked, each with its answer
     */
    static List<Measured> ask(EsriClient esri, List<Row> rows, Consumer<List<Measured>> soFar) {
        List<Measured> measured = new ArrayList<>();
        int failuresInARow = 0;
        for (Row row : rows) {
            Measured answered = ask(esri, row);
            measured.add(answered);
            soFar.accept(List.copyOf(measured));
            failuresInARow = answered.answer() instanceof Unavailable ? failuresInARow + 1 : 0;
            if (failuresInARow == MOST_FAILURES_IN_A_ROW) {
                break;
            }
        }
        return List.copyOf(measured);
    }

    private static Measured ask(EsriClient esri, Row row) {
        try {
            return Measured.of(row, esri.lookUpCandidates(row.query()));
        } catch (GeocoderUnavailable failed) {
            return new Measured(row, new Unavailable(failed.getMessage()));
        }
    }
}
