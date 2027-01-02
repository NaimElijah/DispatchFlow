package com.dispatchflow;

import com.dispatchflow.shared.application.SettableClock;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.EnableScenarios;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.TestExecutionListeners.MergeMode;

/**
 * Marks an integration test: the whole application against a real PostgreSQL container, with a
 * {@code MockMvcTester} for its web layer. The {@code *IT}s that start the application take this
 * annotation, so they share one cached Spring context and one container instead of starting their
 * own. There are two exceptions. {@code WebOverTomcatIT} needs a real Tomcat, so it takes {@link
 * TomcatIntegrationTest} instead, with a context of its own. {@code RunSolveJobDefectIT} takes this
 * annotation, but its {@code @MockitoBean} override changes the cache key, so it gets a context and
 * a container of its own. The {@code *IT}s of the OSRM travel times and route shapes start no
 * application: they run against an OSRM of their own.
 *
 * <p>The core connects as {@code app}, so every adapter call runs on the grants the migrations give
 * it, and Flyway runs as the owner ({@link TestcontainersConfiguration}, ADR-145). A test that must
 * write a row the core can't takes the {@link DatabaseOwner} {@code JdbcClient}.
 *
 * <p>It activates the {@code test} profile alone, whose {@code application-test.properties} turns
 * Flyway on, turns the scheduled jobs off, so none runs against the shared database mid-test, and
 * lets the stand-in session act as the seeded Dispatcher (ADR-140 decision 4, ADR-146 decision 4).
 * So a call under {@code /api/v1} that presents no credential is signed in as that Dispatcher,
 * whom {@link #STAND_IN_DISPATCHER} pins against an exported variable. The stand-in signs in no
 * call that names a host other than loopback, or that a browser sent from another origin's page. A
 * test that needs another role calls its use case with {@link TestActors}. Should several {@code
 * *IT}s need the stand-in to act as another entry, they share one meta-annotation that sets {@code
 * dispatchflow.stand-in.account}, never a {@code @TestPropertySource} each: every different set of
 * properties starts a context and a container of its own.
 *
 * <p>Every such test runs on the {@link SettableClock}, a {@code @Primary} {@code Clock} that stands
 * at {@link SettableClock#START} and moves only when a test advances it; {@link SettableClockReset}
 * puts it back before each test. So a date an order is placed on comes from {@link DaysAhead},
 * counted from that clock's day.
 *
 * <p>A test method may take Spring Modulith's {@code Scenario}, through which an event test
 * publishes or stimulates and waits for its outcome, never sleeping (ADR-166). {@code
 * EnableScenarios} only adds a parameter resolver, so the context stays the shared one. The
 * scenario's {@code publish} and its {@code stimulate} taking a {@code Runnable} or a {@code Supplier}
 * run in a new transaction of the context's one {@code TransactionTemplate}, which Spring Boot makes
 * because the owner's pool has no transaction manager of its own; {@code stimulate((tx, events) ->
 * ...)} runs outside one, as a scheduled job or an incoming call does.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        properties = {
            IntegrationTest.STAND_IN_DISPATCHER,
            IntegrationTest.NO_OPTIMIZER,
            IntegrationTest.FAKE_GEOCODER,
            IntegrationTest.NO_FAKE_GEOCODER,
            IntegrationTest.NO_OSRM
        })
@AutoConfigureMockMvc
@ActiveProfiles(StandInProfiles.TEST)
@Import({TestcontainersConfiguration.class, SettableClock.class})
@TestExecutionListeners(listeners = SettableClockReset.class, mergeMode = MergeMode.MERGE_WITH_DEFAULTS)
@EnableScenarios
public @interface IntegrationTest {

    /**
     * The stand-in's entry, set where it outranks the environment, so a {@code
     * DISPATCHFLOW_STANDIN_ACCOUNT} a developer exported for {@code just core-run} never makes the
     * suite run as another role. A meta-annotation for another entry sets its own.
     */
    String STAND_IN_DISPATCHER = "dispatchflow.stand-in.account=dispatcher";

    /**
     * The optimizer's address, a closed loopback port, set where it outranks the environment, so a
     * {@code DISPATCHFLOW_OPTIMIZER_BASEURL} exported for {@code just core-run} never sends a test's
     * solve to a running optimizer: the solve ends as <em>optimizer unavailable</em>.
     */
    String NO_OPTIMIZER = "dispatchflow.optimizer.base-url=http://127.0.0.1:1";

    /**
     * The geocoder's mode, the fake, set where it outranks the environment, so a {@code
     * DISPATCHFLOW_GEOCODER_MODE=real} exported for the demo never makes the suite call Esri, pay for
     * a lookup or send a test address out (ADR-139 decision 4, ADR-173 decision 4). The {@code test}
     * profile refuses {@code real} besides.
     */
    String FAKE_GEOCODER = "dispatchflow.geocoder.mode=fake";

    /**
     * The fake's address, a closed loopback port, so a test that reaches the geocoder through the
     * context never depends on a WireMock left running: a lookup there ends as the geocoder being
     * unavailable. A test that needs answers runs its own WireMock and builds the client on it.
     */
    String NO_FAKE_GEOCODER = "dispatchflow.esri.fake-base-url=http://127.0.0.1:1";

    /**
     * OSRM's address, a closed loopback port, set where it outranks the environment, so a {@code
     * DISPATCHFLOW_OSRM_BASEURL} exported for {@code just core-run} never sends a test's point to a
     * running OSRM: a snap there ends as the road network being unavailable. The tests' travel times
     * are made up, and the {@code *IT}s of the OSRM travel times and route shapes start their own
     * OSRM.
     */
    String NO_OSRM = "dispatchflow.osrm.base-url=http://127.0.0.1:1";
}
