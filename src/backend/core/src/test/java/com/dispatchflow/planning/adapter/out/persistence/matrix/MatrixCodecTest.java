package com.dispatchflow.planning.adapter.out.persistence.matrix;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.InflaterInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The stored form of a matrix, which ADR-231 fixes: a change to it could leave the stored rows
 * unfound, unreadable or read wrongly, so these tests hold the bytes and not only the round trip.
 * And what the codec makes of a stored value it never writes, whose text no failure may quote
 * (NFR-19).
 */
class MatrixCodecTest {

    /** One location more than a plan's matrix has at most, which is 15 depots and 200 customers. */
    private static final int MOST_LOCATIONS = 216;

    private static final int FOUR_VALUES = 4;

    private static final List<Integer> VALUES = List.of(0, 258, -1, 70_000);

    @Test
    void GivenTwoLocations_WhenHashed_ThenTheSha256OfEachLatitudeThenLongitude() throws Exception {
        byte[] doubles = ByteBuffer.allocate(4 * Double.BYTES)
                .putDouble(31.25)
                .putDouble(34.79)
                .putDouble(31.262)
                .putDouble(34.8)
                .array();

        assertThat(MatrixCodec.hash(List.of(GeoPoint.of(31.25, 34.79), GeoPoint.of(31.262, 34.8))))
                .isEqualTo(MessageDigest.getInstance("SHA-256").digest(doubles));
    }

    @Test
    void GivenValues_WhenDeflated_ThenLittleEndianInt32s() throws Exception {
        byte[] raw = new InflaterInputStream(new ByteArrayInputStream(MatrixCodec.deflate(VALUES))).readAllBytes();

        assertThat(raw).containsExactly(0, 0, 0, 0, 2, 1, 0, 0, -1, -1, -1, -1, 112, 17, 1, 0);
    }

    @Test
    void GivenAsManyLocationsAsAPlanHas_WhenRoundTripped_ThenEveryValueKept() {
        // Random numbers shrink little, so the part is many times the codec's chunk.
        List<Integer> values = new Random(191)
                .ints((long) MOST_LOCATIONS * MOST_LOCATIONS, -1, 20_000)
                .boxed()
                .toList();

        assertThat(MatrixCodec.inflate(MatrixCodec.deflate(values), values.size()))
                .isEqualTo(values);
    }

    @Test
    void GivenLocations_WhenWrittenAsJson_ThenPairsWithTheLatitudeFirst() {
        assertThat(MatrixCodec.toLocationsJson(List.of(GeoPoint.of(31.25, 34.79), GeoPoint.of(31.262, 34.8))))
                .isEqualTo("[[31.25,34.79],[31.262,34.8]]");
    }

    @Test
    void GivenLocations_WhenWrittenAndReadAsJson_ThenTheSamePoints() {
        List<GeoPoint> locations = List.of(GeoPoint.of(31.245500000000003, 34.7925), GeoPoint.of(-31.2, -0.000023));

        assertThat(MatrixCodec.parseLocations(MatrixCodec.toLocationsJson(locations)))
                .isEqualTo(locations);
    }

    @Test
    void GivenAPartThatIsNotFourValues_WhenInflated_ThenRefused() {
        byte[] whole = MatrixCodec.deflate(VALUES);

        for (byte[] damaged : List.of(
                new byte[0],
                new byte[] {1, 2, 3},
                Arrays.copyOf(whole, whole.length - 1),
                MatrixCodec.deflate(VALUES.subList(0, 3)),
                MatrixCodec.deflate(List.of(0, 258, -1, 70_000, 5)))) {
            assertThatThrownBy(() -> MatrixCodec.inflate(damaged, FOUR_VALUES)).isInstanceOf(StoredStateInvalid.class);
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[[31.25,34.79]", // cut short
                "[[31.25,34.79]] []", // more after it
                "{\"a\":[31.25,34.79]}", // no list
                "[31.25,34.79]", // no pairs
                "[[31.25]]",
                "[[31.25,34.79,31.25]]",
                "[[\"31.25\",34.79]]",
                "[[31.25,null]]",
                "[[91.31,34.79]]", // no such latitude
                "[[31.25,1e400]]" // more than a double holds
            })
    void GivenATextThatIsNoListOfLocations_WhenRead_ThenRefusedNamingNoneOfIt(String stored) {
        assertThatThrownBy(() -> MatrixCodec.parseLocations(stored))
                .isInstanceOf(StoredStateInvalid.class)
                .hasMessageNotContainingAny("31", "34.79", "1e400");
    }

    @Test
    void GivenANumberTooLongForADouble_WhenRead_ThenRefusedNamingNoneOfIt() {
        String number = "9".repeat(400);

        assertThatThrownBy(() -> MatrixCodec.parseLocations("[[31.25," + number + "]]"))
                .isInstanceOf(StoredStateInvalid.class)
                .hasMessageNotContaining("999")
                .hasNoCause();
    }
}
