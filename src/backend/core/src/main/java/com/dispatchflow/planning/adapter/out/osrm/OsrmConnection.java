package com.dispatchflow.planning.adapter.out.osrm;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Where OSRM answers, and how long the core waits for an answer, bound once at startup, so a missing
 * or refused value stops the start, naming its key.
 *
 * <p>The base URL has no default, so a deployment that leaves it out stops at startup: the dev stack's
 * Compose file points it at the {@code osrm} service, {@code just core-run} at that service's port on
 * the host, and the tests at a closed one, so none reaches a running OSRM. The timeout is
 * 10 seconds in {@code application.properties}, twice the 5 seconds NFR-57 gives a plan's matrix, so a
 * slow moment doesn't fail a solve. An environment variable outranks either, under Spring Boot's
 * relaxed name: {@code DISPATCHFLOW_OSRM_BASEURL} and {@code DISPATCHFLOW_OSRM_TIMEOUT}.
 */
@Component
final class OsrmConnection {

    /** OSRM's base URL's key, such as {@code http://osrm:5000}. */
    static final String BASE_URL = "dispatchflow.osrm.base-url";

    /** The timeout's key: how long one call waits for its whole answer, 10 seconds by default. */
    static final String TIMEOUT = "dispatchflow.osrm.timeout";

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    /** A duration written with no unit, such as {@code 10}, which Spring Boot reads as milliseconds. */
    private static final Pattern BARE_NUMBER = Pattern.compile("[+-]?\\d+");

    private final URI baseUrl;
    private final Duration timeout;

    /**
     * Binds the values.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when the base URL is missing or not an HTTP URL with a host, or the
     *     timeout is missing, has no unit or isn't positive, naming the key
     */
    OsrmConnection(Environment environment) {
        Binder binder = Binder.get(environment);
        this.baseUrl = parseHttpUrl(requireSetting(binder, BASE_URL, String.class));
        if (BARE_NUMBER
                .matcher(requireSetting(binder, TIMEOUT, String.class).strip())
                .matches()) {
            throw new IllegalStateException(
                    "OSRM's " + TIMEOUT + " needs its unit, such as 10s: a bare number would be read as milliseconds");
        }
        this.timeout = requireSetting(binder, TIMEOUT, Duration.class);
        if (!timeout.isPositive()) {
            throw new IllegalStateException("OSRM's " + TIMEOUT + " is not positive");
        }
    }

    /**
     * OSRM's base URL, with no trailing slash, which each service's path follows.
     *
     * @return the base URL
     */
    URI baseUrl() {
        return baseUrl;
    }

    /**
     * How long one call waits for its whole answer.
     *
     * @return the timeout, more than zero
     */
    Duration timeout() {
        return timeout;
    }

    private static URI parseHttpUrl(String value) {
        URI url;
        try {
            url = URI.create(value.strip());
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("OSRM's " + BASE_URL + " is not a URL", malformed);
        }
        if (url.getScheme() == null || !HTTP_SCHEMES.contains(url.getScheme()) || url.getHost() == null) {
            throw new IllegalStateException("OSRM's " + BASE_URL + " is not an http or https URL with a host");
        }
        String text = url.toString();
        return text.endsWith("/") ? URI.create(text.substring(0, text.length() - 1)) : url;
    }

    private static <T> T requireSetting(Binder binder, String key, Class<T> type) {
        return binder.bind(key, Bindable.of(type))
                .orElseThrow(() -> new IllegalStateException("OSRM's " + key + " is missing or set empty"));
    }
}
