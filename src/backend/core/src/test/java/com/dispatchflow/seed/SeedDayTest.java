package com.dispatchflow.seed;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link SeedDay#read}'s refusals (#113 <em>Done when</em>: "a broken seed file stops the start and
 * names the entry"). Each case asserts the whole message, because {@code "depot"} and {@code
 * "window"} appear in more than one refusal, so a word alone wouldn't pin which one fired. A reader
 * that let any of these through would start the context with a day a solve misreads.
 */
class SeedDayTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private static final String D = "11111111-1111-1111-1111-111111111111";
    private static final String V = "22222222-2222-2222-2222-222222220001";
    private static final String V2 = "22222222-2222-2222-2222-222222220002";
    private static final String A = "0198c3a0-5d1e-7a01-8a00-00000000e001";
    private static final String A2 = "0198c3a0-5d1e-7a01-8a00-00000000e002";
    private static final String O = "44444444-4444-4444-4444-444444440001";
    private static final String OTHER = "99999999-9999-9999-9999-999999999999";

    private static final String DEPOT =
            "{\"id\":\"" + D + "\",\"latitude\":31.25,\"longitude\":34.79,\"opens\":\"08:00\",\"closes\":\"18:00\"}";
    private static final String VEHICLE = vehicle(V);
    private static final String DRIVER = driver(A, V, "08:00", "16:00");
    private static final String ORDER =
            "{\"id\":\"" + O + "\",\"latitude\":31.25,\"longitude\":34.79,\"windowStart\":\"09:00\","
                    + "\"windowEnd\":\"12:00\",\"weightKg\":10,\"volumeL\":50,\"serviceMinutes\":8,\"priority\":3}";

    @ParameterizedTest(name = "{1}")
    @MethodSource("brokenEntries")
    void GivenABrokenSeedEntry_WhenLoaded_ThenLoadingFailsNamingTheEntryAndTheFault(String json, String message) {
        assertThatThrownBy(() -> SeedDay.read(MAPPER, json.getBytes(UTF_8), "test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(message);
    }

    @Test
    void GivenBytesThatAreNotJson_WhenLoaded_ThenTheMessageNamesOnlyWhereItBroke() {
        // A bare token Jackson quotes in its own message ("Unrecognized token 's3cr3tValue'"), so the
        // test fails if the code ever appends the parser's message or chains it as the cause.
        assertThatThrownBy(() -> SeedDay.read(MAPPER, "{\"key\": s3cr3tValue}".getBytes(UTF_8), "test"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageMatching("The seed file test isn't JSON, at line 1, column \\d+")
                .hasMessageNotContaining("s3cr3tValue")
                .hasNoCause();
    }

    private static Stream<Arguments> brokenEntries() {
        String tooLongName = "A".repeat(101);
        return Stream.of(
                // Nesting past the parser's limit throws a StreamConstraintsException, which carries no
                // location, so the message leaves the line and column out rather than failing on them.
                Arguments.of("[".repeat(501), "The seed file test isn't JSON"),
                Arguments.of("[]", "The seed file test: the file isn't a JSON object"),
                Arguments.of(
                        envelope("\"vehicles\":[],\"drivers\":[],\"orders\":[]"),
                        "The seed file test: the file is missing an object depot"),
                Arguments.of(
                        envelope("\"depot\":" + DEPOT + ",\"drivers\":[],\"orders\":[]"),
                        "The seed file test: the file is missing an array vehicles"),
                Arguments.of(
                        day(DEPOT.replace("\"id\":\"" + D + "\"", "\"id\":\"not-a-uuid\""), "", "", ""),
                        "The seed file test: the depot has a id \"not-a-uuid\" that is no UUID"),
                Arguments.of(
                        day(DEPOT.replace("\"id\":\"" + D + "\",", ""), "", "", ""),
                        "The seed file test: the depot is missing a text id"),
                Arguments.of(
                        day(DEPOT.replace("\"latitude\":31.25,", ""), "", "", ""),
                        "The seed file test: the depot is missing a number latitude"),
                Arguments.of(
                        day(DEPOT.replace("\"latitude\":31.25", "\"latitude\":200"), "", "", ""),
                        "The seed file test: the depot has a location that isn't WGS 84 degrees"),
                Arguments.of(
                        day(DEPOT.replace("\"opens\":\"08:00\"", "\"opens\":\"25:00\""), "", "", ""),
                        "The seed file test: the depot has a opens \"25:00\" that is no time of day"),
                Arguments.of(
                        day(
                                DEPOT.replace(
                                        "\"opens\":\"08:00\",\"closes\":\"18:00\"",
                                        "\"opens\":\"18:00\",\"closes\":\"08:00\""),
                                "",
                                "",
                                ""),
                        "The seed file test: the depot closes before it opens"),
                Arguments.of(
                        day(
                                DEPOT.replace(
                                        "\"opens\":\"08:00\",\"closes\":\"18:00\"",
                                        "\"opens\":\"08:00\",\"closes\":\"08:00\""),
                                "",
                                "",
                                ""),
                        "The seed file test: the depot closes before it opens"),
                Arguments.of(
                        day(
                                DEPOT,
                                vehicle(V).replace("\"startDepot\":\"" + D + "\"", "\"startDepot\":\"" + OTHER + "\""),
                                "",
                                ""),
                        "The seed file test: vehicle " + V + " starts or ends at a depot the seed has no depot for"),
                Arguments.of(
                        day(
                                DEPOT,
                                vehicle(V).replace("\"endDepot\":\"" + D + "\"", "\"endDepot\":\"" + OTHER + "\""),
                                "",
                                ""),
                        "The seed file test: vehicle " + V + " starts or ends at a depot the seed has no depot for"),
                Arguments.of(
                        day(DEPOT, vehicle(V).replace("\"name\":\"Van\"", "\"name\":\" \""), "", ""),
                        "The seed file test: vehicle " + V + " has a blank name"),
                Arguments.of(
                        day(DEPOT, vehicle(V).replace("\"name\":\"Van\"", "\"name\":\"" + tooLongName + "\""), "", ""),
                        "The seed file test: vehicle " + V + " has a name that is not plain text in range"),
                Arguments.of(
                        day(DEPOT, vehicle(V).replace("\"weightKg\":1000", "\"weightKg\":0"), "", ""),
                        "The seed file test: vehicle " + V + " has a weightKg that is not a positive weight in range"),
                Arguments.of(
                        day(DEPOT, vehicle(V).replace("\"volumeL\":5000", "\"volumeL\":-1"), "", ""),
                        "The seed file test: vehicle " + V + " has a volumeL that is not a positive volume in range"),
                Arguments.of(
                        day(DEPOT, vehicle(V).replace("\"weightKg\":1000,", ""), "", ""),
                        "The seed file test: vehicle " + V + " is missing a number weightKg"),
                Arguments.of(
                        day(DEPOT, VEHICLE + "," + VEHICLE, "", ""),
                        "The seed file test: vehicle " + V + " is listed twice"),
                Arguments.of(
                        day(DEPOT, VEHICLE, driver(A, OTHER, "08:00", "16:00"), ""),
                        "The seed file test: driver " + A + " drives a vehicle the seed has no vehicle for"),
                Arguments.of(
                        day(DEPOT, VEHICLE, driver(A, V, "16:00", "08:00"), ""),
                        "The seed file test: driver " + A + " has a shift that ends before it starts"),
                Arguments.of(
                        day(DEPOT, VEHICLE, driver(A, V, "08:00", "08:00"), ""),
                        "The seed file test: driver " + A + " has a shift that ends before it starts"),
                Arguments.of(
                        day(DEPOT, VEHICLE, DRIVER + "," + DRIVER, ""),
                        "The seed file test: driver " + A + " is listed twice"),
                Arguments.of(
                        day(DEPOT, VEHICLE + "," + vehicle(V2), DRIVER + "," + driver(A2, V, "08:00", "16:00"), ""),
                        "The seed file test: driver " + A2 + " drives a vehicle another driver drives"),
                Arguments.of(
                        day(
                                DEPOT,
                                "",
                                "",
                                ORDER.replace(
                                        "\"windowStart\":\"09:00\",\"windowEnd\":\"12:00\"",
                                        "\"windowStart\":\"12:00\",\"windowEnd\":\"10:00\"")),
                        "The seed file test: order " + O + " has a window that ends before it starts"),
                Arguments.of(
                        day(
                                DEPOT,
                                "",
                                "",
                                ORDER.replace(
                                        "\"windowStart\":\"09:00\",\"windowEnd\":\"12:00\"",
                                        "\"windowStart\":\"10:00\",\"windowEnd\":\"10:00\"")),
                        "The seed file test: order " + O + " has a window that ends before it starts"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"serviceMinutes\":8", "\"serviceMinutes\":0")),
                        "The seed file test: order " + O + " has a service time that is not positive"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"serviceMinutes\":8", "\"serviceMinutes\":8.9")),
                        "The seed file test: order " + O + " has a serviceMinutes that is not a whole number"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"serviceMinutes\":8", "\"serviceMinutes\":8.0")),
                        "The seed file test: order " + O + " has a serviceMinutes that is not a whole number"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"serviceMinutes\":8", "\"serviceMinutes\":3000000000")),
                        "The seed file test: order " + O + " has a serviceMinutes that is out of range"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"priority\":3", "\"priority\":2.7")),
                        "The seed file test: order " + O + " has a priority that is not a whole number"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"priority\":3", "\"priority\":9")),
                        "The seed file test: order " + O + " has a priority outside 1 to 5"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER.replace("\"id\":\"" + O + "\"", "\"id\":\"nope\"")),
                        "The seed file test: an order has a id \"nope\" that is no UUID"),
                Arguments.of(
                        day(DEPOT, "", "", ORDER + "," + ORDER), "The seed file test: order " + O + " is listed twice"),
                Arguments.of(
                        day(DEPOT, "", "", "")
                                .replace("\"placedAt\":\"2026-01-05T06:00:00Z\"", "\"placedAt\":\"nope\""),
                        "The seed file test: the file has a placedAt \"nope\" that is no instant"));
    }

    private static String day(String depot, String vehicles, String drivers, String orders) {
        return envelope("\"depot\":" + depot + ",\"vehicles\":[" + vehicles + "],\"drivers\":[" + drivers
                + "],\"orders\":[" + orders + "]");
    }

    private static String envelope(String body) {
        return "{\"placedAt\":\"2026-01-05T06:00:00Z\",\"lastChangedAt\":\"2026-01-05T06:00:00Z\"," + body + "}";
    }

    private static String vehicle(String id) {
        return "{\"id\":\"" + id + "\",\"name\":\"Van\",\"weightKg\":1000,\"volumeL\":5000,\"startDepot\":\"" + D
                + "\",\"endDepot\":\"" + D + "\"}";
    }

    private static String driver(String account, String vehicle, String start, String end) {
        return "{\"account\":\"" + account + "\",\"shiftStart\":\"" + start + "\",\"shiftEnd\":\"" + end
                + "\",\"vehicle\":\"" + vehicle + "\"}";
    }
}
