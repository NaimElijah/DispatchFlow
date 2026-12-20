package com.dispatchflow.orders.adapter.out.geocoding;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriClient;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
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
 * and sent, so a stub whose text the core never sends fails here, not in a demo. No stub may clash
 * with another, and only the catch-all may answer every address.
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
                Arguments.of("רחוב ז'בוטינסקי הבדוי 7, קומה 2, באר שבע", MatchQuality.EXACT));
    }

    private static Optional<GeocodeMatch> lookUp(String typed) {
        EsriClient client = new EsriClient(
                URI.create(fake.baseUrl() + SERVER_PATH), null, Duration.ofSeconds(2), Duration.ofSeconds(2));
        return AddressDetails.withoutDoorDetails(NormalizedAddress.of(Address.of(typed)))
                .flatMap(client::lookUp)
                .map(answer -> answer.match());
    }

    @ParameterizedTest
    @MethodSource("typedAddresses")
    void GivenAStubbedAddressAsADispatcherTypesIt_WhenLookedUp_ThenItsStubAnswersWithItsQuality(
            String typed, MatchQuality quality) {
        assertThat(lookUp(typed)).map(GeocodeMatch::quality).contains(quality);
    }

    @Test
    void GivenAnAddressNoStubNames_WhenLookedUp_ThenTheCatchAllAnswersNoMatch() {
        assertThat(lookUp("רחוב שאין כמותו 999 עיר שאינה")).isEmpty();
    }

    @Test
    void GivenEveryStub_WhenRead_ThenEachNamesItsOwnTextAndOnlyTheCatchAllMatchesAll() throws IOException {
        List<JsonNode> stubs;
        try (Stream<Path> files = Files.list(ROOT.resolve("mappings"))) {
            stubs = files.filter(file -> file.toString().endsWith(".json"))
                    .map(file -> JSON.readTree(file.toFile()))
                    .toList();
        }
        List<JsonNode> catchAll = stubs.stream()
                .filter(stub -> stub.path("request").path("formParameters").isMissingNode())
                .toList();
        List<String> texts = stubs.stream()
                .map(stub -> stub.path("request")
                        .path("formParameters")
                        .path("SingleLine")
                        .path("equalTo")
                        .asString(""))
                .filter(text -> !text.isEmpty())
                .toList();
        int catchAllPriority = catchAll.getFirst().path("priority").asInt();

        assertThat(catchAll).as("catch-all stubs").hasSize(1);
        assertThat(texts).as("stubbed texts").hasSize(stubs.size() - 1).doesNotHaveDuplicates();
        assertThat(stubs)
                .filteredOn(stub -> stub != catchAll.getFirst())
                .allSatisfy(stub -> assertThat(stub.path("priority").asInt()).isLessThan(catchAllPriority));
    }
}
