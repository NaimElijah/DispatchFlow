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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.event.KeyValuePair;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.support.ResourcePropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A JSON log line masks every member named on the scrubber's list or ending in one of its stems,
 * from an SLF4J key-value pair or the MDC alike, but for the ECS formatter's own service and thread
 * names (NFR-19, ADR-164). Each line goes through Spring
 * Boot's own encoder, configured from the real {@code application.properties} and nothing else, so
 * these tests also prove that Spring Boot finds the scrubber in {@code META-INF/spring.factories} on
 * the classpath and can make it. The encoder runs on a logger context of its own, so the
 * application's logging is never touched.
 */
class LogScrubberTest {

    private static final String MASK = "[redacted]";
    private static final String PHONE = "0501234567";
    private static final String MESSAGE = "Something happened";
    private static final String THREAD = "worker-7";
    private static final String ECS = "ecs";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LoggerContext context = new LoggerContext();
    private StructuredLogEncoder encoder;

    @BeforeEach
    void startTheEncoderFromTheApplicationsProperties() throws IOException {
        encoder = startEncoder(ECS, Map.of());
    }

    @AfterEach
    void stopTheEncoder() {
        encoder.stop();
        context.stop();
    }

    /**
     * An encoder writing the given format, configured from {@code application.properties} beneath
     * the given exported variables. Only these count: a variable exported on this machine changes
     * nothing here.
     */
    private StructuredLogEncoder startEncoder(String format, Map<String, Object> exported) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        MutablePropertySources sources = environment.getPropertySources();
        sources.replace(
                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, exported));
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.addLast(new ResourcePropertySource("classpath:application.properties"));
        context.putObject(Environment.class.getName(), environment);
        StructuredLogEncoder started = new StructuredLogEncoder();
        started.setContext(context);
        started.setFormat(format);
        started.start();
        return started;
    }

    private void restartEncoder(String format, Map<String, Object> exported) throws IOException {
        encoder.stop();
        encoder = startEncoder(format, exported);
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

    /** Another customizer, which a setting could name in the scrubber's place. */
    static final class KeepsEveryMember implements StructuredLoggingJsonMembersCustomizer<Object> {

        @Override
        public void customize(JsonWriter.Members<Object> members) {
            // Changes nothing: it only takes the setting's place.
        }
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

    @ParameterizedTest
    @ValueSource(
            strings = {
                "customerPhone",
                "newEmail",
                "dispatchPhone",
                "newPhone",
                "newName",
                "newAddress",
                "passwordHash",
                "tokenHash",
                "phoneHash",
                "apiKey",
                "driverContact",
                "positionFix",
                "reply",
                "names",
                "recipients",
                "locations",
                "positions"
            })
    void GivenAFieldNameTheContractsUse_WhenItIsLogged_ThenItIsMasked(String name) {
        JsonNode line = lineOf(new KeyValuePair(name, PHONE));

        assertThat(line.path(name).asString()).isEqualTo(MASK);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "customerContact",
                "orderRecipient",
                "contact",
                "contacts",
                "newContact",
                "otherName",
                "access",
                "comments",
                "commentDue",
                "lastPositions",
                "fixes",
                "locationPoint",
                "newLocation",
                "waypoints",
                "newHash",
                "newTokenHash",
                "photos",
                "signatures"
            })
    void GivenAPersonalValuesNameInTheCoresCode_WhenItIsLogged_ThenItIsMasked(String name) {
        JsonNode line = lineOf(new KeyValuePair(name, PHONE));

        assertThat(line.path(name).asString()).isEqualTo(MASK);
    }

    @ParameterizedTest
    @ValueSource(floats = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
    void GivenAFloatJsonCantHold_WhenItIsLogged_ThenTheLineIsStillJson(float ratio) {
        JsonNode line = lineOf(new KeyValuePair("ratio", ratio));

        assertThat(line.path("ratio").asString()).isEqualTo(Float.toString(ratio));
    }

    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void GivenANumberJsonCantHold_WhenItIsLogged_ThenTheLineIsStillJson(double cost) {
        JsonNode line = lineOf(new KeyValuePair("cost", cost));

        assertThat(line.path("cost").asString()).isEqualTo(Double.toString(cost));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "ipAddress",
                "pickup_addresses",
                "workPhones",
                "backupEmail",
                "ccEmails",
                "dbPassword",
                "oldPasswords",
                "sessionToken",
                "apiTokens",
                "clientSecret",
                "sharedSecrets",
                "deliveryNote",
                "stopNotes"
            })
    void GivenANameEndingInAPersonalStem_WhenItIsLogged_ThenItIsMasked(String name) {
        JsonNode line = lineOf(new KeyValuePair(name, PHONE));

        assertThat(line.path(name).asString()).isEqualTo(MASK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"solverName", "hostname"})
    void GivenANameEndingInNameButNotOnTheList_WhenItIsLogged_ThenItIsKept(String name) {
        JsonNode line = lineOf(new KeyValuePair(name, "value"));

        assertThat(line.path(name).asString()).isEqualTo("value");
    }

    @Test
    void GivenADottedKeyEndingInAListedName_WhenItIsLogged_ThenTheNestedValueIsMasked() {
        JsonNode line = lineOf(new KeyValuePair("customer.phone", PHONE), new KeyValuePair("error.phone", PHONE));

        // ECS nests a dotted key, so the member's own name is the last part.
        assertThat(line.path("customer").path("phone").asString()).isEqualTo(MASK);
        assertThat(line.path("error").path("phone").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain(PHONE);
    }

    @ParameterizedTest
    @CsvSource({"logstash, customer.phone", "gelf, _customer.phone"})
    void GivenAFlatFormatAndADottedKeyEndingInAListedName_WhenItIsLogged_ThenTheValueIsMasked(
            String format, String writtenKey) throws IOException {
        restartEncoder(format, Map.of());

        JsonNode line = lineOf(new KeyValuePair("customer.phone", PHONE));

        // A flat format writes the dotted key as one member's name.
        assertThat(line.path(writtenKey).asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain(PHONE);
    }

    @ParameterizedTest
    @CsvSource({"ecs, phone", "logstash, phone.number", "gelf, _phone.number"})
    void GivenADottedKeyStartingWithAListedName_WhenItIsLoggedInAnyFormat_ThenTheValueIsMasked(
            String format, String writtenKey) throws IOException {
        restartEncoder(format, Map.of());

        JsonNode line = lineOf(new KeyValuePair("phone.number", PHONE));

        // ECS nests the key and masks the whole object under phone; a flat format writes one member.
        assertThat(line.path(writtenKey).asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain(PHONE);
    }

    @Test
    void GivenAFlatFormatAndAKeyNamedLikeTheFormattersOwnMember_WhenItIsLogged_ThenItIsMasked() throws IOException {
        restartEncoder("logstash", Map.of());

        JsonNode line = lineOf(new KeyValuePair("service.name", "Dana Cohen"));

        // Only the formatter's nested members are spared; this one is the caller's own key.
        assertThat(line.path("service.name").asString()).isEqualTo(MASK);
        assertThat(line.toString()).doesNotContain("Dana Cohen");
    }

    @Test
    void GivenAnObjectOrListUnderAListedName_WhenItIsLogged_ThenTheWholeValueIsMasked() {
        JsonNode line = lineOf(
                new KeyValuePair("address", Map.of("street", "Herzl 12", "city", "Be'er Sheva")),
                new KeyValuePair("location", List.of(31.2518, 34.7913)),
                new KeyValuePair("phones", List.of(PHONE, "0527654321")));

        assertThat(line.path("address").asString()).isEqualTo(MASK);
        assertThat(line.path("location").asString()).isEqualTo(MASK);
        assertThat(line.path("phones").toString()).isEqualTo(JSON.writeValueAsString(MASK));
        assertThat(line.toString()).doesNotContain("Herzl", "31.2518", PHONE, "0527654321");
    }

    @Test
    void GivenAListedNameInsideAListOfObjects_WhenItIsLogged_ThenEachValueIsMasked() {
        JsonNode line = lineOf(new KeyValuePair("stops", List.of(Map.of("phone", PHONE, "sequence", 1))));

        JsonNode stop = line.path("stops").path(0);
        assertThat(stop.path("phone").asString()).isEqualTo(MASK);
        assertThat(stop.path("sequence").asInt()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"com.dispatchflow.web.LogScrubberTest$KeepsEveryMember", ""})
    void GivenAnExportedCustomizerSetting_WhenALineIsWritten_ThenTheScrubberStillMasks(String customizer)
            throws IOException {
        restartEncoder(ECS, Map.of("LOGGING_STRUCTURED_JSON_CUSTOMIZER", customizer));

        JsonNode line = lineOf(new KeyValuePair("phone", PHONE));

        assertThat(line.path("phone").asString()).isEqualTo(MASK);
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

    /** The inventory's test needs every personal field on the list itself, not caught by a stem by chance. */
    @ParameterizedTest
    @ValueSource(strings = {"backupPhone", "deliveryNote", "sessionToken"})
    void GivenANameOnlyAStemCatches_WhenLookedUpOnTheList_ThenItIsNotListed(String name) {
        assertThat(LogScrubber.isListed(name)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"emailSetBy", "EMAIL_SET_BY", "email-set-by"})
    void GivenAListedNameInAnyCaseOrSeparator_WhenLookedUpOnTheList_ThenItIsListed(String name) {
        assertThat(LogScrubber.isListed(name)).isTrue();
    }
}
