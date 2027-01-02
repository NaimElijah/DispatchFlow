package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.StandInProfiles;
import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriProperties;
import java.net.URI;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Which geocoder the core calls, and the guards on it, checked once at startup (ADR-139 decision 4,
 * ADR-173 decision 4). One setting picks it, {@value #MODE}: {@code fake}, the default, calls the
 * WireMock fake of Esri and needs no key; {@code real} calls Esri itself with {@code
 * DISPATCHFLOW_ESRI_API_KEY}. The key alone never selects Esri, and a blank mode reads as {@code
 * fake}.
 *
 * <p>The guards. Each refusal stops the start, names the setting at fault and never quotes the API
 * key or a URL:
 *
 * <ul>
 *   <li>the {@code test} profile refuses {@code real}, so no integration test spends the day's
 *       lookups, pays for them or sends a test address out, even with the demo's variables exported
 *       in the shell;
 *   <li>{@code fake} needs exactly one active profile, {@code dev}, {@code test}, {@code e2e} or
 *       {@code schema-draft}, matched as the stand-ins match their own profiles: a deployment that
 *       forgot the mode fails at startup rather than retrying for 24 hours against a fake that
 *       isn't there (FR-64). {@code fake} also needs the fake's base URL, which each run that uses
 *       the fake sets;
 *   <li>{@code real} needs a key that isn't blank and an {@code https} base URL. It doesn't need
 *       the fake's base URL.
 * </ul>
 *
 * <p>Once the guards pass it logs one INFO line naming the mode and nothing else, so a core calling
 * Esri, and paying for it, shows it in its log.
 *
 * <p>The demo runs {@code real} under {@code dev}, so the key never joins the stand-ins' provider
 * credentials, whose presence stops a {@code dev} core (ADR-147).
 */
@Component
final class GeocoderProperties {

    /** The mode's key, which {@code DISPATCHFLOW_GEOCODER_MODE} sets. */
    static final String MODE = "dispatchflow.geocoder.mode";

    /** The cache's name for answers from Esri itself. */
    static final String ESRI = "esri";

    /** The cache's name for answers from the fake, so one is never served once Esri is selected. */
    static final String ESRI_FAKE = "esri-fake";

    /**
     * The profile {@code @IntegrationTest} and {@code @TomcatIntegrationTest} activate, which
     * refuses {@code real}.
     */
    static final String TEST_PROFILE = StandInProfiles.TEST;

    /**
     * The profiles that may run the fake, one at a time: the stand-ins' two, the end-to-end tests'
     * and the schema draft's (ADR-139 decision 4).
     */
    static final Set<String> FAKE_PROFILES = Set.of(StandInProfiles.DEV, TEST_PROFILE, "e2e", "schema-draft");

    private static final String HTTPS = "https";

    private static final Logger log = LoggerFactory.getLogger(GeocoderProperties.class);

    /** The geocoders the core can call. */
    enum Mode {
        /** The WireMock fake of Esri, the default. */
        FAKE,
        /** Esri itself, with a key. */
        REAL
    }

    private final Mode mode;
    private final URI baseUrl;
    private final @Nullable String apiKey;

    /**
     * Binds the mode and applies the guards.
     *
     * @param environment the core's configuration, whose active profiles the guards read
     * @param esri Esri's settings
     * @throws IllegalStateException when the mode is neither {@code fake} nor {@code real}, or a
     *     guard refuses; the message names the setting at fault and never quotes the API key or a
     *     URL
     */
    GeocoderProperties(Environment environment, EsriProperties esri) {
        this.mode = modeOf(environment);
        List<String> active = Arrays.asList(environment.getActiveProfiles());
        if (mode == Mode.REAL) {
            if (active.contains(TEST_PROFILE)) {
                throw new IllegalStateException("The geocoder's " + MODE + " is real, but the test profile is active:"
                        + " no test may call Esri");
            }
            if (esri.apiKey().isEmpty()) {
                throw new IllegalStateException("The geocoder's " + MODE + " is real, but DISPATCHFLOW_ESRI_API_KEY ("
                        + EsriProperties.API_KEY + ") is unset or blank");
            }
            if (!HTTPS.equals(esri.baseUrl().getScheme())) {
                throw new IllegalStateException(
                        "The geocoder's " + MODE + " is real, but " + EsriProperties.BASE_URL + " is not https");
            }
            this.baseUrl = esri.baseUrl();
            this.apiKey = esri.apiKey().get();
        } else {
            if (active.size() != 1 || !FAKE_PROFILES.contains(active.getFirst())) {
                throw new IllegalStateException("The geocoder's " + MODE + " is fake, but the active profiles are "
                        + active + ": the fake runs under exactly one of "
                        + FAKE_PROFILES.stream().sorted().toList()
                        + ", so set it to real anywhere else");
            }
            this.baseUrl = esri.fakeBaseUrl()
                    .orElseThrow(() -> new IllegalStateException("The geocoder's " + MODE + " is fake, but "
                            + EsriProperties.FAKE_BASE_URL + " (DISPATCHFLOW_ESRI_FAKEBASEURL) is unset: the run"
                            + " that uses the fake sets its address"));
            this.apiKey = null;
        }
        log.atInfo().addKeyValue("mode", mode.name().toLowerCase(Locale.ROOT)).log("Geocoder mode chosen");
    }

    /**
     * The geocoder the core calls.
     *
     * @return the mode
     */
    Mode mode() {
        return mode;
    }

    /**
     * The base URL of the geocoder the mode picks: Esri's, or the fake's.
     *
     * @return the base URL
     */
    URI baseUrl() {
        return baseUrl;
    }

    /**
     * The key to send, which only the {@code real} mode sends.
     *
     * @return the key, or null in {@code fake} mode
     */
    @Nullable
    String apiKey() {
        return apiKey;
    }

    /**
     * The name the cache keeps this geocoder's answers under.
     *
     * @return {@value #ESRI} or {@value #ESRI_FAKE}
     */
    String provider() {
        return mode == Mode.REAL ? ESRI : ESRI_FAKE;
    }

    /**
     * A form that names the mode and never the key.
     *
     * @return the mode and the base URL
     */
    @Override
    public String toString() {
        return "GeocoderProperties[mode=" + mode + ", baseUrl=" + baseUrl + "]";
    }

    private static Mode modeOf(Environment environment) {
        String value = Binder.get(environment)
                .bind(MODE, Bindable.of(String.class))
                .map(String::strip)
                .orElse("");
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "", "fake" -> Mode.FAKE;
            case "real" -> Mode.REAL;
            default -> throw new IllegalStateException("The geocoder's " + MODE + " must be fake or real");
        };
    }
}
