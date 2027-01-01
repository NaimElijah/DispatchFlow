package com.dispatchflow.planning.adapter.out.osrm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.shared.GeoPoint;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@link OsrmTable}: OSRM's answer becomes a {@link TravelMatrix}, row-major, rounded up, with zero
 * from each point to itself and no route where either table has none, and an answer of another
 * shape or with a value no matrix can hold is refused (FR-66, ADR-052).
 */
class OsrmTableTest {

    private static final GeoPoint DEPOT = GeoPoint.of(31.2520, 34.7915);
    private static final GeoPoint NORTH = GeoPoint.of(31.2620, 34.7915);
    private static final GeoPoint EAST = GeoPoint.of(31.2520, 34.8015);
    private static final List<GeoPoint> TWO = List.of(DEPOT, NORTH);
    private static final List<List<Double>> WHOLE = rows(row(0.0, 1.0), row(1.0, 0.0));

    @SafeVarargs
    private static List<@Nullable List<@Nullable Double>> rows(@Nullable List<@Nullable Double>... rows) {
        return Arrays.asList(rows);
    }

    private static List<@Nullable Double> row(@Nullable Double... values) {
        return Arrays.asList(values);
    }

    @Test
    void GivenThreePoints_WhenMapped_ThenRowMajorInTheOrderOfThePoints() {
        OsrmTable table = new OsrmTable(
                rows(row(0.0, 12.0, 13.0), row(21.0, 0.0, 23.0), row(31.0, 32.0, 0.0)),
                rows(row(0.0, 120.0, 130.0), row(210.0, 0.0, 230.0), row(310.0, 320.0, 0.0)));

        TravelMatrix matrix = table.toMatrix(List.of(DEPOT, NORTH, EAST));

        assertThat(matrix.locations()).containsExactly(DEPOT, NORTH, EAST);
        assertThat(matrix.seconds()).containsExactly(0, 12, 13, 21, 0, 23, 31, 32, 0);
        assertThat(matrix.metres()).containsExactly(0, 120, 130, 210, 0, 230, 310, 320, 0);
    }

    @Test
    void GivenFractionalSeconds_WhenMapped_ThenRoundedAsDocumented() {
        OsrmTable table = new OsrmTable(rows(row(0.0, 412.1), row(412.9, 0.0)), rows(row(0.0, 0.1), row(5_000.0, 0.0)));

        TravelMatrix matrix = table.toMatrix(TWO);

        assertThat(matrix.seconds()).containsExactly(0, 413, 413, 0);
        assertThat(matrix.metres()).containsExactly(0, 1, 5_000, 0);
    }

    @Test
    void GivenADiagonalOtherThanZero_WhenMapped_ThenZeroFromEachPointToItself() {
        // OSRM answers a point to itself with the road it snaps to, which can be a few metres.
        OsrmTable table = new OsrmTable(rows(row(3.2, 61.0), row(71.0, 0.4)), rows(row(12.0, 500.0), row(612.0, 7.5)));

        TravelMatrix matrix = table.toMatrix(TWO);

        assertThat(matrix.seconds()).containsExactly(0, 61, 71, 0);
        assertThat(matrix.metres()).containsExactly(0, 500, 612, 0);
    }

    @Test
    void GivenNoRouteInEitherTable_WhenMapped_ThenNoRouteInBothLists() {
        OsrmTable table = new OsrmTable(rows(row(0.0, null), row(7.0, 0.0)), rows(row(0.0, 70.0), row(null, 0.0)));

        TravelMatrix matrix = table.toMatrix(TWO);

        assertThat(matrix.seconds()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
        assertThat(matrix.metres()).containsExactly(0, TravelMatrix.NO_ROUTE, TravelMatrix.NO_ROUTE, 0);
    }

    static Stream<Arguments> unreadableTables() {
        return Stream.of(
                Arguments.argumentSet("no durations", new OsrmTable(null, WHOLE)),
                Arguments.argumentSet("no distances", new OsrmTable(WHOLE, null)),
                Arguments.argumentSet("a row short", new OsrmTable(WHOLE, rows(row(0.0, 1.0)))),
                Arguments.argumentSet(
                        "a row too many", new OsrmTable(WHOLE, rows(row(0.0, 1.0), row(1.0, 0.0), row(1.0, 1.0)))),
                Arguments.argumentSet(
                        "a value too many", new OsrmTable(rows(row(0.0, 1.0, 2.0), row(1.0, 0.0)), WHOLE)),
                Arguments.argumentSet("a missing row", new OsrmTable(rows(row(0.0, 1.0), null), WHOLE)),
                Arguments.argumentSet("a value short", new OsrmTable(rows(row(0.0, 1.0), row(1.0)), WHOLE)),
                Arguments.argumentSet("a negative value", new OsrmTable(rows(row(0.0, -0.1), row(1.0, 0.0)), WHOLE)),
                Arguments.argumentSet(
                        "a value past an integer",
                        new OsrmTable(WHOLE, rows(row(0.0, 2_147_483_647.5), row(1.0, 0.0)))),
                Arguments.argumentSet("not a number", new OsrmTable(rows(row(0.0, Double.NaN), row(1.0, 0.0)), WHOLE)));
    }

    @ParameterizedTest
    @MethodSource("unreadableTables")
    void GivenATableOfAnotherShape_WhenMapped_ThenRoadNetworkUnavailable(OsrmTable table) {
        assertThatThrownBy(() -> table.toMatrix(TWO))
                .isInstanceOf(RoadNetworkUnavailable.class)
                .hasMessage(OsrmTable.UNREADABLE);
    }
}
