package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.shared.IsraelDateTime;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Map;
import java.util.Properties;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.logging.LogFile;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.logback.LogbackLoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.support.ResourcePropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code just core-run}'s pinned options outrank what a developer exported, as Spring Boot ranks
 * the command line above the environment: no {@code SERVER_ADDRESS} widens a core that signs
 * callers in without a credential, and none turns Flyway off (ADR-146 decision 4, ADR-148 decision
 * 3). The local run uses Israel's zone, however it is started (ADR-152). And its console is
 * readable text carrying the trace ID, while the file it is given gets the JSON lines that other
 * runs write to their console (ADR-164).
 */
@ExtendWith(OutputCaptureExtension.class)
class TestDispatchFlowApplicationTest {

    private static final String SERVER_ADDRESS = "server.address";
    private static final String FLYWAY = "spring.flyway.enabled";
    private static final String CONSOLE_FORMAT = "logging.structured.format.console";
    private static final String FILE_FORMAT = "logging.structured.format.file";
    private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String PHONE = "0501234567";
    private static final String EMAIL = "dana@example.com";
    private static final String MESSAGE = "Request handled";
    private static final String RESTORED = "Logging restored";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** An environment with the given variables exported, and the given command line above them. */
    private static StandardEnvironment environment(Map<String, Object> exported, String... commandLine) {
        StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .replace(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, exported));
        environment.getPropertySources().addFirst(new SimpleCommandLinePropertySource(commandLine));
        ConfigurationPropertySources.attach(environment);
        return environment;
    }

    /** The environment a booted application has, with nothing exported and no command line. */
    private static StandardEnvironment applicationPropertiesAlone() throws IOException {
        StandardEnvironment environment = environment(Map.of());
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        return environment;
    }

    @Test
    void GivenAnExportedServerAddressAndFlywayOff_WhenCoreRunsOptionsApply_ThenTheLoopbackAndFlywayWin() {
        Map<String, Object> exported = Map.of("SERVER_ADDRESS", "0.0.0.0", "SPRING_FLYWAY_ENABLED", "false");

        StandardEnvironment pinned =
                environment(exported, TestDispatchFlowApplication.withPinnedOptions(new String[0]));

        // Without the pins the exported values would win, so the pins are what this proves.
        assertThat(environment(exported).getProperty(SERVER_ADDRESS)).isEqualTo("0.0.0.0");
        assertThat(pinned.getProperty(SERVER_ADDRESS)).isEqualTo("127.0.0.1");
        assertThat(pinned.getProperty(FLYWAY)).isEqualTo("true");
    }

    @Test
    void GivenArgumentsOfItsOwn_WhenCoreRunsOptionsApply_ThenTheyArePassedOnBeforeThePins() {
        assertThat(TestDispatchFlowApplication.withPinnedOptions(new String[] {"--debug"}))
                .startsWith("--debug")
                .contains("--server.address=127.0.0.1", "--spring.flyway.enabled=true");
    }

    @Test
    void GivenAStructuredConsoleExported_WhenCoreRunsOptionsApply_ThenTheConsoleIsTextAndTheFileIsEcs() {
        Map<String, Object> exported = Map.of("LOGGING_STRUCTURED_FORMAT_CONSOLE", "ecs");

        StandardEnvironment pinned =
                environment(exported, TestDispatchFlowApplication.withPinnedOptions(new String[0]));

        // An empty format is what makes Spring Boot write the console as text.
        assertThat(pinned.getProperty(CONSOLE_FORMAT)).isEmpty();
        assertThat(pinned.getProperty(FILE_FORMAT)).isEqualTo("ecs");
        assertThat(pinned.getProperty("logging.pattern.correlation")).isEqualTo("%correlationId{traceId(32)}");
    }

    /**
     * Starts Spring Boot's own logging system with the local run's options, as {@code just core-run}
     * does. Afterwards it puts the JVM's logging back as a booted application leaves it, started from
     * {@code application.properties} alone: an integration test's cached context in the same JVM, as
     * an IDE's "run all" makes, then still logs JSON. Starting again resets logback, which closes the
     * file before the temporary folder is deleted.
     */
    @Test
    void GivenTheLocalRun_WhenARequestIsLogged_ThenTheConsoleLineIsTextWithTheTraceIdAndTheFileLineIsJson(
            CapturedOutput output, @TempDir Path logs) throws IOException {
        Path file = logs.resolve("core.log");
        StandardEnvironment environment = environment(
                Map.of("LOGGING_FILE_NAME", file.toString()),
                TestDispatchFlowApplication.withPinnedOptions(new String[0]));
        environment.getPropertySources().addLast(new ResourcePropertySource("classpath:application.properties"));
        LogbackLoggingSystem logging = new LogbackLoggingSystem(getClass().getClassLoader());
        Properties systemProperties = (Properties) System.getProperties().clone();
        try {
            logging.cleanUp();
            logging.beforeInitialize();
            logging.initialize(new LoggingInitializationContext(environment), null, LogFile.get(environment));
            try (MDC.MDCCloseable trace = MDC.putCloseable("traceId", TRACE_ID);
                    MDC.MDCCloseable email = MDC.putCloseable("email", EMAIL)) {
                LoggerFactory.getLogger(TestDispatchFlowApplicationTest.class)
                        .atInfo()
                        .addKeyValue("phone", PHONE)
                        .log(MESSAGE);
            }

            String console = output.getOut()
                    .lines()
                    .filter(text -> text.contains(MESSAGE))
                    .findFirst()
                    .orElseThrow();
            assertThat(console)
                    .doesNotStartWith("{")
                    .contains("[" + TRACE_ID + "] ")
                    .doesNotContain(PHONE, EMAIL);
            JsonNode line = JSON.readTree(Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .filter(text -> text.contains(MESSAGE))
                    .findFirst()
                    .orElseThrow());
            assertThat(line.path("traceId").asString()).isEqualTo(TRACE_ID);
            assertThat(line.path("phone").asString()).isEqualTo("[redacted]");
            assertThat(line.path("email").asString()).isEqualTo("[redacted]");
        } finally {
            logging.cleanUp();
            logging.beforeInitialize();
            logging.initialize(new LoggingInitializationContext(applicationPropertiesAlone()), null, null);
            System.setProperties(systemProperties);
        }

        LoggerFactory.getLogger(TestDispatchFlowApplicationTest.class).info(RESTORED);
        assertThat(output.getOut()
                        .lines()
                        .filter(text -> text.contains(RESTORED))
                        .findFirst()
                        .orElseThrow())
                .startsWith("{");
    }

    /**
     * The surefire JVM already runs in Israel's zone, so the test starts the JVM's default
     * elsewhere. That {@code main} calls this first is read, not tested: starting {@code main} needs
     * a database.
     */
    @Test
    void GivenAJvmInAnotherZone_WhenTheLocalRunPicksItsZone_ThenItIsIsraels() {
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

            TestDispatchFlowApplication.useIsraelTime();

            assertThat(ZoneId.systemDefault()).isEqualTo(IsraelDateTime.ZONE);
        } finally {
            TimeZone.setDefault(before);
        }
    }
}
