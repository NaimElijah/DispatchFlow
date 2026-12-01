package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.event.KeyValuePair;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.support.ResourcePropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A JSON log line masks every member named on the scrubber's list, from an SLF4J key-value pair or
 * the MDC alike (NFR-19, ADR-164). Each line goes through Spring Boot's own ECS encoder, configured
 * from the real {@code application.properties}, so these tests also prove that the property turns
 * the scrubber on. The encoder runs on a logger context of its own, so the application's logging
 * is never touched.
 */
class LogScrubberTest {

    private static final String MASK = "[redacted]";
    private static final String PHONE = "0501234567";
    private static final String MESSAGE = "Something happened";
    private static final String THREAD = "worker-7";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LoggerContext context = new LoggerContext();
    private final StructuredLogEncoder encoder = new StructuredLogEncoder();

    @BeforeEach
    void startTheEncoderFromTheApplicationsProperties() throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        // Only the committed file counts: a variable exported on this machine changes nothing here.
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        context.putObject(Environment.class.getName(), environment);
        encoder.setContext(context);
        encoder.setFormat("ecs");
        encoder.start();
    }

    @AfterEach
    void stopTheEncoder() {
        encoder.stop();
        context.stop();
    }

    private JsonNode lineOf(Map<String, String> mdc, KeyValuePair... pairs) {
        LoggingEvent event = new LoggingEvent(
                LogScrubberTest.class.getName(),
                context.getLogger(LogScrubberTest.class),
                Level.INFO,
                MESSAGE,
                null,
                null);
        event.setThreadName(THREAD);
        event.setMDCPropertyMap(mdc);
        for (KeyValuePair pair : pairs) {
            event.addKeyValuePair(pair);
        }
        return JSON.readTree(encoder.encode(event));
    }

    private JsonNode lineOf(KeyValuePair... pairs) {
        return lineOf(Map.of(), pairs);
    }

    @Test
    void GivenAKeyValuePairNamedOnTheList_WhenItIsLogged_ThenTheJsonLineMasksItsValue() {
        JsonNode line = lineOf(new KeyValuePair("phone", PHONE));

        assertThat(line.path("phone").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain(PHONE);
    }

    @Test
    void GivenAnMdcEntryNamedOnTheList_WhenItIsLogged_ThenTheJsonLineMasksItsValue() {
        JsonNode line = lineOf(Map.of("email", "dana@example.com"));

        assertThat(line.path("email").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain("dana@example.com");
    }

    @Test
    void GivenAFieldNotOnTheList_WhenItIsLogged_ThenTheJsonLineKeepsItsValue() {
        JsonNode line = lineOf(new KeyValuePair("status", 400), new KeyValuePair("code", "INVALID_REQUEST"));

        assertThat(line.path("status").asInt()).isEqualTo(400);
        assertThat(line.path("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(line.path("message").asString()).isEqualTo(MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"phone_number", "PhoneNumber", "PHONE", "phone-number", "Entrance_Code"})
    void GivenANameWrittenInAnotherCaseOrWithSeparators_WhenItIsLogged_ThenItIsMasked(String name) {
        JsonNode line = lineOf(new KeyValuePair(name, PHONE));

        assertThat(line.path(name).asString()).isEqualTo(MASK);
    }

    @Test
    void GivenADottedKeyEndingInAListedName_WhenItIsLogged_ThenTheNestedValueIsMasked() {
        JsonNode line = lineOf(new KeyValuePair("customer.phone", PHONE), new KeyValuePair("error.phone", PHONE));

        // ECS nests a dotted key, so the member's own name is the last part.
        assertThat(line.path("customer").path("phone").asString()).isEqualTo(MASK);
        assertThat(line.path("error").path("phone").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain(PHONE);
    }

    @Test
    void GivenAnObjectOrListUnderAListedName_WhenItIsLogged_ThenTheWholeValueIsMasked() {
        JsonNode line = lineOf(
                new KeyValuePair("address", Map.of("street", "Herzl 12", "city", "Be'er Sheva")),
                new KeyValuePair("location", List.of(31.2518, 34.7913)));

        assertThat(line.path("address").asString()).isEqualTo(MASK);
        assertThat(line.path("location").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain("Herzl", "31.2518");
    }

    @Test
    void GivenAListedNameInsideAListOfObjects_WhenItIsLogged_ThenEachValueIsMasked() {
        JsonNode line = lineOf(new KeyValuePair("stops", List.of(Map.of("phone", PHONE, "sequence", 1))));

        JsonNode stop = line.path("stops").path(0);
        assertThat(stop.path("phone").asString()).isEqualTo(MASK);
        assertThat(stop.path("sequence").asInt()).isEqualTo(1);
    }

    @Test
    void GivenTheKeysTheCoreLogsToday_WhenLogged_ThenNoneIsMasked() {
        Map<String, String> mdc = Map.of(
                "traceId", "4bf92f3577b34da6a3ce929d0e0e4736",
                "accountId", "account-1",
                "sessionId", "session-1");
        List<String> keys = List.of(
                "status",
                "code",
                "items",
                "itemCount",
                "exception",
                "detail",
                "subject",
                "operation",
                "nextTry",
                "aggregate",
                "stored",
                "listed");

        JsonNode line = lineOf(
                mdc,
                keys.stream().map(key -> new KeyValuePair(key, key + "-value")).toArray(KeyValuePair[]::new));

        keys.forEach(key -> assertThat(line.path(key).asString()).as(key).isEqualTo(key + "-value"));
        mdc.forEach(
                (key, value) -> assertThat(line.path(key).asString()).as(key).isEqualTo(value));
    }

    @Test
    void GivenTheFormattersOwnNameMembers_WhenALineIsWritten_ThenTheyAreKept() {
        JsonNode line = lineOf();

        assertThat(line.path("service").path("name").asString()).isEqualTo("dispatchflow-core");
        assertThat(line.path("process").path("thread").path("name").asString()).isEqualTo(THREAD);
        assertThat(line.path("log").path("logger").asString()).isEqualTo(LogScrubberTest.class.getName());
    }
}
