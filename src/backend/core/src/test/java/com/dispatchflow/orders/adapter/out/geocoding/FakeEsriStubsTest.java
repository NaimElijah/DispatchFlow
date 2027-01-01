package com.dispatchflow.orders.adapter.out.geocoding;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.adapter.in.web.importfile.OrderFileReadResult;
import com.dispatchflow.orders.adapter.in.web.importfile.OrderFileReader;
import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriClient;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.ImportColumn;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The dev stack's fake Esri, {@code infra/deploy/wiremock}, served as the wiremock service serves it
 * and asked as the core asks it: an address typed as a dispatcher would type it is normalized, cut
 * and sent, so a stub whose text the core never sends fails here, not in a demo: every stub's text
 * must be one an address below is sent as. No stub may clash with another, and only the catch-all
 * may answer every address.
 *
 * <p>The demo day's stubs, in {@code mappings/demo-day/}, are written by the research project's
 * {@code demo_day} command from the demo CSV's addresses (ADR-219), with its own copy of FR-398's
 * normalization. Each address of the core's copy of that file is looked up here as the import's
 * customer would be, so a drift between the two normalizations for the demo's addresses, or an
 * address with no stub, fails here. The Python copy is held to the core's own
 * {@code NormalizedAddressTest} cases by {@code test_fake_esri.py}.
 */
class FakeEsriStubsTest {

    /** The stubs, as reached from src/backend/core, where the tests run. */
    private static final Path ROOT = Path.of("../../../infra/deploy/wiremock");

    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";
    private static final String DEMO_FILE = "/import/demo-day.csv";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @RegisterExtension
    static final WireMockExtension fake = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().bindAddress("127.0.0.1").usingFilesUnderDirectory(ROOT.toString()))
            .build();

    static Stream<Arguments> typedAddresses() {
        return Stream.of(
                Arguments.of("רחוב הדוגמה 12, דירה 4, באר שבע", MatchQuality.EXACT),
                Arguments.of("שד' הבדיה, באר שבע", MatchQuality.PARTIAL),
                Arguments.of("רח' התאומים 3 באר שבע", MatchQuality.AMBIGUOUS),
                Arguments.of("רחוב ז'בוטינסקי הבדוי 7, קומה 2, באר שבע", MatchQuality.EXACT),
                Arguments.of("רחוב הדמיון 8, באר שבע", MatchQuality.PARTIAL),
                Arguments.of("רחוב המשוער 40, כניסה ב, באר שבע", MatchQuality.EXACT),
                Arguments.of("רחוב שלא נמצא 1, באר שבע", MatchQuality.PARTIAL),
                Arguments.of("בית יד לבנים, באר שבע", MatchQuality.PARTIAL));
    }

    /** The addresses whose stubs answer a failure, with the reason the core then gives. */
    static Stream<Arguments> failingAddresses() {
        return Stream.of(
                Arguments.of("רחוב המפתח הפג 1, באר שבע", "esri 498"),
                Arguments.of("רחוב האסור 1, באר שבע", "status 403"),
                Arguments.of("רחוב העומס 1, באר שבע", "status 429"),
                Arguments.of("רחוב התקלה 1, באר שבע", "status 500"));
    }

    /** Every address of the demo day's CSV, as the core's copy of it holds them. */
    static Stream<String> demoAddresses() {
        byte[] bytes;
        try (InputStream file = FakeEsriStubsTest.class.getResourceAsStream(DEMO_FILE)) {
            bytes = Objects.requireNonNull(file, DEMO_FILE + " is on the test classpath")
                    .readAllBytes();
        } catch (IOException e) {
            throw new AssertionError(DEMO_FILE + " could not be read", e);
        }
        OrderFileReadResult read = new OrderFileReader().read(bytes);
        assertThat(read).isInstanceOf(OrderFileReadResult.Read.class);
        return ((OrderFileReadResult.Read) read)
                .rows().stream().map(row -> row.value(ImportColumn.ADDRESS).orElseThrow());
    }

    private static Optional<GeocodeQuery> cutDoorDetails(String typed) {
        return AddressDetails.withoutDoorDetails(NormalizedAddress.of(Address.of(typed)));
    }

    private static Optional<GeocodeMatch> lookUp(String typed) {
        EsriClient client = new EsriClient(
                URI.create(fake.baseUrl() + SERVER_PATH), null, Duration.ofSeconds(2), Duration.ofSeconds(2));
        return cutDoorDetails(typed).flatMap(client::lookUp).map(answer -> answer.match());
    }

    @ParameterizedTest
    @MethodSource("typedAddresses")
    void GivenAStubbedAddressAsADispatcherTypesIt_WhenLookedUp_ThenItsStubAnswersWithItsQuality(
            String typed, MatchQuality quality) {
        assertThat(lookUp(typed)).map(GeocodeMatch::quality).contains(quality);
    }

    @ParameterizedTest
    @MethodSource("failingAddresses")
    void GivenAnAddressWhoseStubFails_WhenLookedUp_ThenTheGeocoderIsUnavailableWithItsReason(
            String typed, String reason) {
        assertThatThrownBy(() -> lookUp(typed))
                .isInstanceOf(GeocoderUnavailable.class)
                .hasMessage(reason);
    }

    @ParameterizedTest
    @MethodSource("demoAddresses")
    void GivenADemoDayAddress_WhenLookedUp_ThenItsStubAnswersAnExactMatch(String typed) {
        assertThat(lookUp(typed)).map(GeocodeMatch::quality).contains(MatchQuality.EXACT);
    }

    @Test
    void GivenTheDemoFile_WhenItsAddressesAreCut_ThenEachIsSentWhole() {
        assertThat(demoAddresses())
                .hasSize(60)
                .allSatisfy(typed -> assertThat(cutDoorDetails(typed))
                        .map(GeocodeQuery::text)
                        .contains(NormalizedAddress.of(Address.of(typed)).text()));
    }

    @Test
    void GivenEveryStub_WhenItsTextIsCompared_ThenAnAddressAboveIsSentAsIt() throws IOException {
        Stream<String> typed = Stream.concat(typedAddresses(), failingAddresses())
                .map(arguments -> (String) arguments.get()[0]);
        Set<String> sent = Stream.concat(typed, demoAddresses())
                .map(address -> cutDoorDetails(address).orElseThrow().text())
                .collect(Collectors.toSet());

        assertThat(stubbedTexts(stubs())).isSubsetOf(sent);
    }

    @Test
    void GivenAnAddressNoStubNames_WhenLookedUp_ThenTheCatchAllAnswersNoMatch() {
        assertThat(lookUp("רחוב שאין כמותו 999 עיר שאינה")).isEmpty();
    }

    @Test
    void GivenEveryStub_WhenRead_ThenEachNamesItsOwnTextAndOnlyTheCatchAllMatchesAll() throws IOException {
        List<JsonNode> stubs = stubs();
        List<JsonNode> catchAll = stubs.stream()
                .filter(stub -> stub.path("request").path("formParameters").isMissingNode())
                .toList();
        List<String> texts = stubbedTexts(stubs);

        assertThat(catchAll).as("catch-all stubs").hasSize(1);
        int catchAllPriority = catchAll.getFirst().path("priority").asInt();
        assertThat(texts).as("stubbed texts").hasSize(stubs.size() - 1).doesNotHaveDuplicates();
        assertThat(stubs)
                .filteredOn(stub -> stub != catchAll.getFirst())
                .allSatisfy(stub -> assertThat(stub.path("priority").asInt()).isLessThan(catchAllPriority));
    }

    /** Every stub, the demo day's folder included, since WireMock reads the folder's tree. */
    private static List<JsonNode> stubs() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT.resolve("mappings"))) {
            return files.filter(file -> file.toString().endsWith(".json"))
                    .map(file -> JSON.readTree(file.toFile()))
                    .toList();
        }
    }

    private static List<String> stubbedTexts(List<JsonNode> stubs) {
        return stubs.stream()
                .map(stub -> stub.path("request")
                        .path("formParameters")
                        .path("SingleLine")
                        .path("equalTo")
                        .asString(""))
                .filter(text -> !text.isEmpty())
                .toList();
    }
}
