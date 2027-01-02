package com.dispatchflow.orders.adapter.out.osrm;

import java.net.URI;
import java.util.Set;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Where OSRM answers, bound once at startup, so a missing or refused value stops the start, naming
 * its key. Planning's OSRM adapter reads the same key, through a class of its own: no module uses
 * another's adapter classes (DL §2.3), and both ask the same road network.
 *
 * <p>The base URL has no default, as the optimizer's has none: the dev stack's Compose file points
 * it at the {@code osrm} service, {@code just core-run} at the port Compose publishes, and the
 * integration tests at a closed one, so no integration test reaches a running OSRM. An environment
 * variable under Spring Boot's relaxed name, {@code DISPATCHFLOW_OSRM_BASEURL}, outranks a
 * properties file's value.
 */
@Component
final class RoadSnapConnection {

    /** The setting that holds OSRM's base URL, such as {@code http://osrm:5000}. */
    static final String BASE_URL = "dispatchflow.osrm.base-url";

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    private final URI baseUrl;

    /**
     * Binds the value.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when the base URL is missing or not an http or https URL with a
     *     host, naming the key
     */
    RoadSnapConnection(Environment environment) {
        String value = Binder.get(environment)
                .bind(BASE_URL, Bindable.of(String.class))
                .map(String::strip)
                .orElse("");
        if (value.isEmpty()) {
            throw new IllegalStateException("OSRM's " + BASE_URL + " is missing or set empty");
        }
        this.baseUrl = parseHttpUrl(value);
    }

    /**
     * OSRM's base URL, which each service's path follows.
     *
     * @return the base URL
     */
    URI baseUrl() {
        return baseUrl;
    }

    private static URI parseHttpUrl(String value) {
        URI url;
        try {
            url = URI.create(value);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("OSRM's " + BASE_URL + " is not a URL", malformed);
        }
        if (url.getScheme() == null || !HTTP_SCHEMES.contains(url.getScheme()) || url.getHost() == null) {
            throw new IllegalStateException("OSRM's " + BASE_URL + " is not an http or https URL with a host");
        }
        return url;
    }
}
