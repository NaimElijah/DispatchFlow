package com.dispatchflow.orders.adapter.out.roaddata;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * The service area read from a boundary file (FR-320), in a context holding the adapter alone: the
 * committed Be'er Sheva boundary, {@code infra/osrm/beer-sheva.geojson}, by default, other files
 * the tests write, and the files that must fail the start. Maven runs the tests from {@code
 * src/backend/core}, as {@code just core-run} runs the core, so the default path reaches the
 * committed file.
 */
class BoundaryFileServiceAreasTest {

    /** Be'er Sheva's central bus station. */
    private static final GeoPoint CENTRAL_BEER_SHEVA = GeoPoint.of(31.2433, 34.7965);

    /** Tel Aviv's Dizengoff Square, about 75 km north of the committed boundary. */
    private static final GeoPoint TEL_AVIV = GeoPoint.of(32.0779, 34.7740);

    /** Inside the committed clip, by its south-west corner. */
    private static final GeoPoint INSIDE_THE_CLIPS_CORNER = GeoPoint.of(31.20, 34.72);

    /** Just south of the committed clip's southern edge, at latitude 31.19. */
    private static final GeoPoint SOUTH_OF_THE_CLIP = GeoPoint.of(31.18, 34.80);

    /** No variable a developer exported reaches the adapter, as in the stand-ins' tests. */
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(BoundaryFileServiceAreas.class);

    private ApplicationContextRunner runnerWithBoundary(String value) {
        return runner.withPropertyValues(BoundaryFileServiceAreas.PROPERTY + "=" + value);
    }

    private static ServiceAreas serviceAreas(AssertableApplicationContext context) {
        assertThat(context).hasNotFailed();
        return context.getBean(ServiceAreas.class);
    }

    /** Asserts the boundary file fails the start, naming the variable and saying why. */
    private void assertStartupFailsNamingTheVariable(Path file, String reason) {
        runnerWithBoundary(file.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining(BoundaryFileServiceAreas.VARIABLE)
                        .hasMessageContaining(reason));
    }

    /** The whole failure as the startup log would print it, causes included. */
    private static String stackTraceOf(Throwable failure) {
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace));
        return trace.toString();
    }

    @Test
    void GivenTheBoundary_WhenLoading_ThenCentralBeerShevaIsInside() {
        runner.run(context -> assertThat(serviceAreas(context).getCurrent().contains(CENTRAL_BEER_SHEVA))
                .isTrue());
    }

    @Test
    void GivenTheBoundary_WhenLoading_ThenTelAvivIsOutside() {
        runner.run(context -> assertThat(serviceAreas(context).getCurrent().contains(TEL_AVIV))
                .isFalse());
    }

    @Test
    void GivenNoVariable_WhenTheContextStarts_ThenTheCommittedClipLoads() {
        runner.run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.getCurrent().contains(INSIDE_THE_CLIPS_CORNER)).isTrue();
            assertThat(areas.getCurrent().contains(SOUTH_OF_THE_CLIP)).isFalse();
        });
    }

    @Test
    void GivenABlankVariable_WhenTheContextStarts_ThenTheDefaultBoundaryLoads() {
        runnerWithBoundary(" ")
                .run(context -> assertThat(serviceAreas(context).getCurrent().contains(CENTRAL_BEER_SHEVA))
                        .isTrue());
    }

    @Test
    void GivenTheVariableNamingAMissingFile_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder) {
        Path missing = folder.resolve("missing.geojson");

        new ApplicationContextRunner()
                .withInitializer(
                        ProcessEnvironment.holding(Map.of("DISPATCHFLOW_SERVICEAREA_BOUNDARY", missing.toString())))
                .withUserConfiguration(BoundaryFileServiceAreas.class)
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining("DISPATCHFLOW_SERVICEAREA_BOUNDARY")
                        .hasMessageContaining(missing.toString()));
    }

    @Test
    void GivenTheVariableNamingAFileOfAnotherBoundary_WhenStarting_ThenThatBoundaryLoads(@TempDir Path folder)
            throws IOException {
        Path telAviv = Files.writeString(folder.resolve("tel-aviv.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90, 32.00], [34.90, 32.20], [34.70, 32.20], [34.70, 32.00]
                ]]}
                """);

        runnerWithBoundary(telAviv.toString()).run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.getCurrent().contains(TEL_AVIV)).isTrue();
            assertThat(areas.getCurrent().contains(CENTRAL_BEER_SHEVA)).isFalse();
        });
    }

    @Test
    void GivenAMultiPolygonFeature_WhenStarting_ThenEveryPartIsInside(@TempDir Path folder) throws IOException {
        Path both = Files.writeString(folder.resolve("both.geojson"), """
                {"type": "Feature", "properties": {}, "geometry": {"type": "MultiPolygon", "coordinates": [
                  [[[34.70, 32.00], [34.90, 32.00], [34.90, 32.20], [34.70, 32.20], [34.70, 32.00]]],
                  [[[34.71, 31.19], [34.90, 31.19], [34.90, 31.39], [34.71, 31.39], [34.71, 31.19]]]
                ]}}
                """);

        runnerWithBoundary(both.toString()).run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.getCurrent().contains(TEL_AVIV)).isTrue();
            assertThat(areas.getCurrent().contains(CENTRAL_BEER_SHEVA)).isTrue();
        });
    }

    @Test
    void GivenAFileHoldingALine_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path line = Files.writeString(folder.resolve("line.geojson"), """
                {"type": "LineString", "coordinates": [[34.70, 32.00], [34.90, 32.00]]}
                """);

        runnerWithBoundary(line.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining(BoundaryFileServiceAreas.VARIABLE)
                        .hasMessageContaining("LineString"));
    }

    @Test
    void GivenAFileThatIsNotJson_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path broken = Files.writeString(folder.resolve("broken.geojson"), "{\"type\": \"Polygon\", ");

        runnerWithBoundary(broken.toString())
                .run(context ->
                        assertThat(context).getFailure().hasStackTraceContaining(BoundaryFileServiceAreas.VARIABLE));
    }

    @Test
    void GivenAnEmptyMultiPolygon_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path empty = Files.writeString(folder.resolve("empty.geojson"), """
                {"type": "MultiPolygon", "coordinates": []}
                """);

        assertStartupFailsNamingTheVariable(empty, "no area");
    }

    @Test
    void GivenAPolygonWhoseRingHasNoPosition_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path empty = Files.writeString(folder.resolve("empty-ring.geojson"), """
                {"type": "Polygon", "coordinates": [[]]}
                """);

        assertStartupFailsNamingTheVariable(empty, "no area");
    }

    @Test
    void GivenABoundaryInIsraeliGridMetres_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path metres = Files.writeString(folder.resolve("itm.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [178000, 570000], [192000, 570000], [192000, 592000], [178000, 592000], [178000, 570000]
                ]]}
                """);

        assertStartupFailsNamingTheVariable(metres, "degrees");
    }

    @Test
    void GivenAFileStartingWithAByteOrderMark_WhenStarting_ThenItsBoundaryLoads(@TempDir Path folder)
            throws IOException {
        Path marked = Files.writeString(folder.resolve("marked.geojson"), """
                ﻿{"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90, 32.00], [34.90, 32.20], [34.70, 32.20], [34.70, 32.00]
                ]]}
                """);

        runnerWithBoundary(marked.toString())
                .run(context -> assertThat(serviceAreas(context).getCurrent().contains(TEL_AVIV))
                        .isTrue());
    }

    @Test
    void GivenAFileThatIsNotJson_WhenStarting_ThenTheFailureQuotesNoneOfItsText(@TempDir Path folder)
            throws IOException {
        Path wrongFile = Files.writeString(folder.resolve("wrong.properties"), "token-a1b2c3=value\n");

        runnerWithBoundary(wrongFile.toString()).run(context -> {
            String trace = stackTraceOf(context.getStartupFailure());
            assertThat(trace).contains(BoundaryFileServiceAreas.VARIABLE).contains("line 1");
            assertThat(trace).doesNotContain("a1b2c3");
        });
    }

    @Test
    void GivenTheVariableHoldingNoPath_WhenStarting_ThenStartupFailsNamingTheVariable() {
        runnerWithBoundary("bad\u0000path")
                .run(context ->
                        assertThat(context).getFailure().hasStackTraceContaining(BoundaryFileServiceAreas.VARIABLE));
    }

    @Test
    void GivenAPolygonWithAHole_WhenStarting_ThenAPointInTheHoleIsOutside(@TempDir Path folder) throws IOException {
        Path holed = Files.writeString(folder.resolve("holed.geojson"), """
                {"type": "Polygon", "coordinates": [
                  [[34.70, 31.10], [34.90, 31.10], [34.90, 31.40], [34.70, 31.40], [34.70, 31.10]],
                  [[34.78, 31.22], [34.82, 31.22], [34.82, 31.26], [34.78, 31.26], [34.78, 31.22]]
                ]}
                """);

        runnerWithBoundary(holed.toString()).run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.getCurrent().contains(CENTRAL_BEER_SHEVA)).isFalse();
            assertThat(areas.getCurrent().contains(INSIDE_THE_CLIPS_CORNER)).isTrue();
        });
    }

    @Test
    void GivenAMultiPolygonWhosePartsOverlap_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path overlapping = Files.writeString(folder.resolve("overlapping.geojson"), """
                {"type": "MultiPolygon", "coordinates": [
                  [[[34.70, 31.10], [34.90, 31.10], [34.90, 31.40], [34.70, 31.40], [34.70, 31.10]]],
                  [[[34.80, 31.20], [35.00, 31.20], [35.00, 31.50], [34.80, 31.50], [34.80, 31.20]]]
                ]}
                """);

        assertStartupFailsNamingTheVariable(overlapping, "isn't valid");
    }

    @Test
    void GivenARingThatIsNotClosed_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path open = Files.writeString(folder.resolve("open.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90, 32.00], [34.90, 32.20], [34.70, 32.20], [34.71, 32.01]
                ]]}
                """);

        // The variable is named by the failure that wraps JTS's own refusal of the ring.
        runnerWithBoundary(open.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .hasStackTraceContaining(BoundaryFileServiceAreas.VARIABLE)
                        .hasStackTraceContaining("ring JTS refuses"));
    }

    @Test
    void GivenAPolygonWithNoRing_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path ringless = Files.writeString(folder.resolve("ringless.geojson"), """
                {"type": "Polygon", "coordinates": []}
                """);

        assertStartupFailsNamingTheVariable(ringless, "no ring");
    }

    @Test
    void GivenAPositionWithOneAxis_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path oneAxis = Files.writeString(folder.resolve("one-axis.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90], [34.90, 32.20], [34.70, 32.20], [34.70, 32.00]
                ]]}
                """);

        assertStartupFailsNamingTheVariable(oneAxis, "longitude and a latitude");
    }

    @Test
    void GivenASelfCrossingRing_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path bowtie = Files.writeString(folder.resolve("bowtie.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90, 32.20], [34.90, 32.00], [34.70, 32.20], [34.70, 32.00]
                ]]}
                """);

        runnerWithBoundary(bowtie.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining(BoundaryFileServiceAreas.VARIABLE));
    }
}
