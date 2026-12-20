package com.dispatchflow.orders.adapter.out.geocoding.esri;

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
 * <p>Both base URLs and the timeouts have their defaults in {@code application.properties}: Esri's
 * own geocode server, and the WireMock fake of it on the loopback, which {@code compose.dev.yaml}
 * points at its {@code wiremock} service. The key has none: it comes from the environment alone, as
 * {@code DISPATCHFLOW_ESRI_API_KEY}, whose one home on a laptop is the git-ignored {@code
 * infra/deploy/.env} (ADR-139 decision 4). An environment variable outranks each value, under Spring
 * Boot's relaxed name. {@link #toString()} hides the key.
 */
@Component
public final class EsriProperties {

    /** Esri's geocode server's base URL's key. */
    public static final String BASE_URL = "dispatchflow.esri.base-url";

    /** The WireMock fake's base URL's key, which only the {@code fake} mode reads. */
    public static final String FAKE_BASE_URL = "dispatchflow.esri.fake-base-url";

    /** The API key's key, which {@code DISPATCHFLOW_ESRI_API_KEY} sets. */
    public static final String API_KEY = "dispatchflow.esri.api-key";

    /** The key of how long a connection to Esri may take to open. */
    public static final String CONNECT_TIMEOUT = "dispatchflow.esri.connect-timeout";

    /** The key of how long a whole answer may take once a call is sent. */
    public static final String READ_TIMEOUT = "dispatchflow.esri.read-timeout";

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    private final URI baseUrl;
    private final URI fakeBaseUrl;
    private final Optional<String> apiKey;
    private final Duration connectTimeout;
    private final Duration readTimeout;

    /**
     * Binds the values.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when a base URL is missing or not an http or https URL with a host,
     *     or a timeout is missing or not positive, naming the key and never a value
     */
    public EsriProperties(Environment environment) {
        Binder binder = Binder.get(environment);
        this.baseUrl = httpUrl(BASE_URL, required(binder, BASE_URL, String.class));
        this.fakeBaseUrl = httpUrl(FAKE_BASE_URL, required(binder, FAKE_BASE_URL, String.class));
        String key = binder.bind(API_KEY, Bindable.of(String.class))
                .map(String::strip)
                .orElse("");
        this.apiKey = key.isEmpty() ? Optional.empty() : Optional.of(key);
        this.connectTimeout = positive(CONNECT_TIMEOUT, required(binder, CONNECT_TIMEOUT, Duration.class));
        this.readTimeout = positive(READ_TIMEOUT, required(binder, READ_TIMEOUT, Duration.class));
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
     * The WireMock fake of Esri's geocode server.
     *
     * @return its base URL
     */
    public URI fakeBaseUrl() {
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
        return "EsriProperties[baseUrl=" + baseUrl + ", fakeBaseUrl=" + fakeBaseUrl + ", apiKey="
                + (apiKey.isPresent() ? "[hidden]" : "[unset]") + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout + "]";
    }

    private static URI httpUrl(String key, String value) {
        URI url;
        try {
            url = URI.create(value.strip());
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("Esri's " + key + " is not a URL", malformed);
        }
        if (url.getScheme() == null || !HTTP_SCHEMES.contains(url.getScheme()) || url.getHost() == null) {
            throw new IllegalStateException("Esri's " + key + " is not an http or https URL with a host");
        }
        return url;
    }

    private static Duration positive(String key, Duration value) {
        if (value.isNegative() || value.isZero()) {
            throw new IllegalStateException("Esri's " + key + " must be positive");
        }
        return value;
    }

    private static <T> T required(Binder binder, String key, Class<T> type) {
        return binder.bind(key, Bindable.of(type))
                .orElseThrow(() -> new IllegalStateException("Esri's " + key + " is missing or set empty"));
    }
}
