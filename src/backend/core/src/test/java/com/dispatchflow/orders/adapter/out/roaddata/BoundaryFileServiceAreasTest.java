package com.dispatchflow.orders.adapter.out.roaddata;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.shared.GeoPoint;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * The service area read from the committed Be'er Sheva boundary, {@code
 * infra/osrm/beer-sheva.geojson} (FR-320, #309), in a context holding the adapter alone. Maven runs
 * the tests from {@code src/backend/core}, as {@code just core-run} runs the core, so the default
 * path reaches the committed file.
 */
class BoundaryFileServiceAreasTest {

    /** Be'er Sheva's central bus station. */
    private static final GeoPoint CENTRAL_BEER_SHEVA = GeoPoint.of(31.2433, 34.7965);

    /** Tel Aviv's Dizengoff Square, about 100 km north of the boundary. */
    private static final GeoPoint TEL_AVIV = GeoPoint.of(32.0779, 34.7740);

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(BoundaryFileServiceAreas.class);

    private ApplicationContextRunner withBoundary(String value) {
        return runner.withPropertyValues(BoundaryFileServiceAreas.PROPERTY + "=" + value);
    }

    private static ServiceAreas serviceAreas(AssertableApplicationContext context) {
        assertThat(context).hasNotFailed();
        return context.getBean(ServiceAreas.class);
    }

    @Test
    void GivenTheBoundary_WhenLoading_ThenCentralBeerShevaIsInside() {
        runner.run(context -> assertThat(serviceAreas(context).current().contains(CENTRAL_BEER_SHEVA))
                .isTrue());
    }

    @Test
    void GivenTheBoundary_WhenLoading_ThenTelAvivIsOutside() {
        runner.run(context ->
                assertThat(serviceAreas(context).current().contains(TEL_AVIV)).isFalse());
    }

    @Test
    void GivenNoVariable_WhenTheContextStarts_ThenTheDefaultBoundaryLoads() {
        runner.run(context -> assertThat(serviceAreas(context).current().contains(CENTRAL_BEER_SHEVA))
                .isTrue());
    }

    @Test
    void GivenABlankVariable_WhenTheContextStarts_ThenTheDefaultBoundaryLoads() {
        withBoundary(" ")
                .run(context -> assertThat(serviceAreas(context).current().contains(CENTRAL_BEER_SHEVA))
                        .isTrue());
    }

    @Test
    void GivenTheVariableNamingAMissingFile_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder) {
        Path missing = folder.resolve("missing.geojson");

        withBoundary(missing.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining(BoundaryFileServiceAreas.VARIABLE)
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

        withBoundary(telAviv.toString()).run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.current().contains(TEL_AVIV)).isTrue();
            assertThat(areas.current().contains(CENTRAL_BEER_SHEVA)).isFalse();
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

        withBoundary(both.toString()).run(context -> {
            ServiceAreas areas = serviceAreas(context);
            assertThat(areas.current().contains(TEL_AVIV)).isTrue();
            assertThat(areas.current().contains(CENTRAL_BEER_SHEVA)).isTrue();
        });
    }

    @Test
    void GivenAFileHoldingALine_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path line = Files.writeString(folder.resolve("line.geojson"), """
                {"type": "LineString", "coordinates": [[34.70, 32.00], [34.90, 32.00]]}
                """);

        withBoundary(line.toString())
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

        withBoundary(broken.toString())
                .run(context ->
                        assertThat(context).getFailure().hasStackTraceContaining(BoundaryFileServiceAreas.VARIABLE));
    }

    @Test
    void GivenASelfCrossingRing_WhenStarting_ThenStartupFailsNamingTheVariable(@TempDir Path folder)
            throws IOException {
        Path bowtie = Files.writeString(folder.resolve("bowtie.geojson"), """
                {"type": "Polygon", "coordinates": [[
                  [34.70, 32.00], [34.90, 32.20], [34.90, 32.00], [34.70, 32.20], [34.70, 32.00]
                ]]}
                """);

        withBoundary(bowtie.toString())
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .hasMessageContaining(BoundaryFileServiceAreas.VARIABLE));
    }
}
