package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Esri's settings under {@code dispatchflow.esri}, bound once at startup, so a missing or refused
 * value stops the start, naming its key (ADR-173 decision 4). Which of the two base URLs is called,
 * and whether the key is needed, is {@code GeocoderProperties}'s to say, from the geocoder's mode.
 *
 * <p>Esri's base URL and the timeouts have their defaults in {@code application.properties}. The
 * fake's base URL has none: each run that uses the fake sets it ({@code compose.dev.yaml} to its
 * {@code wiremock} service, {@code just core-run} to the loopback port Compose publishes, the
 * integration tests to a closed one), and only the {@code fake} mode needs it, so it is optional
 * here and {@code GeocoderProperties} requires it in that mode. The key has none either: it comes
 * from the environment alone, as
 * {@code DISPATCHFLOW_ESRI_API_KEY}, whose one home on a laptop is the git-ignored {@code
 * infra/deploy/.env} (ADR-139 decision 4). An environment variable under Spring Boot's relaxed name
 * outranks a properties file's value. {@link #toString()} hides the key.
 */
@Component
public final class EsriProperties {

    /** Esri's geocode server's base URL's key. */
    public static final String BASE_URL = "dispatchflow.esri.base-url";

    /** The setting that holds the WireMock fake's base URL, which only {@code fake} mode calls. */
    public static final String FAKE_BASE_URL = "dispatchflow.esri.fake-base-url";

    /** The setting that holds the API key, which {@code DISPATCHFLOW_ESRI_API_KEY} sets. */
    public static final String API_KEY = "dispatchflow.esri.api-key";

    /** The setting that holds how long a connection to Esri may take to open. */
    public static final String CONNECT_TIMEOUT = "dispatchflow.esri.connect-timeout";

    /** The key of how long a whole answer may take once a call is sent. */
    public static final String READ_TIMEOUT = "dispatchflow.esri.read-timeout";

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    private final URI baseUrl;
    private final Optional<URI> fakeBaseUrl;
    private final Optional<String> apiKey;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    /**
     * Binds the values.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when Esri's base URL is missing, a base URL that is set is not an
     *     http or https URL with a host, or a timeout is missing or not positive; the message names
     *     the setting and never quotes its value
     * @throws org.springframework.boot.context.properties.bind.BindException when a timeout's value
     *     isn't a duration
     */
    public EsriProperties(Environment environment) {
        Binder binder = Binder.get(environment);
        this.baseUrl = parseHttpUrl(BASE_URL, requireSetting(binder, BASE_URL, String.class));
        String fake = binder.bind(FAKE_BASE_URL, Bindable.of(String.class))
                .map(String::strip)
                .orElse("");
        this.fakeBaseUrl = fake.isEmpty() ? Optional.empty() : Optional.of(parseHttpUrl(FAKE_BASE_URL, fake));
        String key = binder.bind(API_KEY, Bindable.of(String.class))
                .map(String::strip)
                .orElse("");
        this.apiKey = key.isEmpty() ? Optional.empty() : Optional.of(key);
        this.connectTimeout = requirePositive(CONNECT_TIMEOUT, requireSetting(binder, CONNECT_TIMEOUT, Duration.class));
        this.readTimeout = requirePositive(READ_TIMEOUT, requireSetting(binder, READ_TIMEOUT, Duration.class));
    }

    /**
     * Esri's geocode server.
     *
     * @return its base URL
     */
    public URI baseUrl() {
        return baseUrl;
    }

    /**
     * The WireMock fake of Esri's geocode server, which only the {@code fake} mode calls.
     *
     * @return its base URL, or empty when the run sets none
     */
    public Optional<URI> fakeBaseUrl() {
        return fakeBaseUrl;
    }

    /**
     * The API key, which only the {@code real} mode needs.
     *
     * @return the key, or empty when it is unset or blank
     */
    public Optional<String> apiKey() {
        return apiKey;
    }

    /**
     * How long a connection may take to open.
     *
     * @return the timeout
     */
    public Duration connectTimeout() {
        return connectTimeout;
    }

    /**
     * How long a whole answer may take once a call is sent.
     *
     * @return the timeout
     */
    public Duration readTimeout() {
        return readTimeout;
    }

    /**
     * A form that names whether the key is set, never the key.
     *
     * @return the settings, with the key hidden
     */
    @Override
    public String toString() {
        return "EsriProperties[baseUrl=" + baseUrl + ", fakeBaseUrl="
                + fakeBaseUrl.map(URI::toString).orElse("[unset]") + ", apiKey="
                + (apiKey.isPresent() ? "[hidden]" : "[unset]") + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout + "]";
    }

    private static URI parseHttpUrl(String key, String value) {
        URI url;
        try {
            url = URI.create(value.strip());
        } catch (IllegalArgumentException malformed) {
            // URI.create's message quotes the value, so only its type goes along.
            throw new IllegalStateException("Esri's " + key + " is not a URL", ValueFreeException.of(malformed));
        }
        if (url.getScheme() == null || !HTTP_SCHEMES.contains(url.getScheme()) || url.getHost() == null) {
            throw new IllegalStateException("Esri's " + key + " is not an http or https URL with a host");
        }
        return url;
    }

    private static Duration requirePositive(String key, Duration value) {
        if (value.isNegative() || value.isZero()) {
            throw new IllegalStateException("Esri's " + key + " must be positive");
        }
        return value;
    }

    private static <T> T requireSetting(Binder binder, String key, Class<T> type) {
        return binder.bind(key, Bindable.of(type))
                .orElseThrow(() -> new IllegalStateException("Esri's " + key + " is missing or set empty"));
    }
}
