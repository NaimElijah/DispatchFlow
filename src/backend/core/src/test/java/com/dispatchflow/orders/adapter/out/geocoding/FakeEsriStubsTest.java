package com.dispatchflow.orders.adapter.out.geocoding;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriClient;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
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
 */
class FakeEsriStubsTest {

    /** The stubs, as reached from src/backend/core, where the tests run. */
    private static final Path ROOT = Path.of("../../../infra/deploy/wiremock");

    private static final String SERVER_PATH = "/arcgis/rest/services/World/GeocodeServer";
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
                Arguments.of("רחוב שלא נמצא 1, באר שבע", MatchQuality.PARTIAL));
    }

    /** The addresses whose stubs answer a failure, with the reason the core then gives. */
    static Stream<Arguments> failingAddresses() {
        return Stream.of(
                Arguments.of("רחוב המפתח הפג 1, באר שבע", "esri 498"),
                Arguments.of("רחוב האסור 1, באר שבע", "status 403"),
                Arguments.of("רחוב העומס 1, באר שבע", "status 429"),
                Arguments.of("רחוב התקלה 1, באר שבע", "status 500"));
    }

    private static Optional<GeocodeQuery> cut(String typed) {
        return AddressDetails.withoutDoorDetails(NormalizedAddress.of(Address.of(typed)));
    }

    private static Optional<GeocodeMatch> lookUp(String typed) {
        EsriClient client = new EsriClient(
                URI.create(fake.baseUrl() + SERVER_PATH), null, Duration.ofSeconds(2), Duration.ofSeconds(2));
        return cut(typed).flatMap(client::lookUp).map(answer -> answer.match());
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

    @Test
    void GivenEveryStub_WhenItsTextIsCompared_ThenAnAddressAboveIsSentAsIt() throws IOException {
        Set<String> sent = Stream.concat(typedAddresses(), failingAddresses())
                .map(arguments -> cut((String) arguments.get()[0]).orElseThrow().text())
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

    private static List<JsonNode> stubs() throws IOException {
        try (Stream<Path> files = Files.list(ROOT.resolve("mappings"))) {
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
