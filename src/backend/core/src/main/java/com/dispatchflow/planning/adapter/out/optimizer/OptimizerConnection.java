package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.planning.domain.SolveLimit;
import java.net.URI;
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Where the optimizer answers, and how long past a solve's limit the core waits for its answer, bound
 * once at startup, so a missing or refused value stops the start, naming its key (ADR-051, ADR-151).
 *
 * <p>The base URL has no default: the dev stack's Compose file points it at the {@code optimizer}
 * service, {@code just core-run} at {@code just optimizer-run}'s port, and the core's tests at a
 * closed one, so none of them reaches a running optimizer. The grace is 30 seconds in {@code
 * application.properties}, the slack ADR-051 gives the optimizer's own backstop; tests set it in
 * milliseconds. An environment variable outranks {@code application.properties}, so it can set
 * either, under Spring Boot's relaxed name: {@code DISPATCHFLOW_OPTIMIZER_BASEURL} and {@code
 * DISPATCHFLOW_OPTIMIZER_GRACE}.
 */
@Component
final class OptimizerConnection {

    /**
     * The configuration key for the optimizer's base URL, whose value looks like {@code
     * http://optimizer:8000}.
     */
    static final String BASE_URL = "dispatchflow.optimizer.base-url";

    /** The grace's key: how long past a solve's limit the call waits, 30 seconds by default. */
    static final String GRACE = "dispatchflow.optimizer.grace";

    private static final Set<String> HTTP_SCHEMES = Set.of("http", "https");

    /** A duration written with no unit, such as {@code 30}, which Spring Boot reads as milliseconds. */
    private static final Pattern BARE_NUMBER = Pattern.compile("[+-]?\\d+");

    private final URI baseUrl;
    private final Duration grace;

    /**
     * Binds the values.
     *
     * @param environment the core's configuration
     * @throws IllegalStateException when the base URL is missing or not an HTTP URL with a host, or the
     *     grace is missing, has no unit or is negative, naming the key
     * @throws org.springframework.boot.context.properties.bind.BindException when the grace can't
     *     be read as a duration, naming the key
     */
    OptimizerConnection(Environment environment) {
        Binder binder = Binder.get(environment);
        this.baseUrl = parseHttpUrl(requireSetting(binder, BASE_URL, String.class));
        if (BARE_NUMBER
                .matcher(requireSetting(binder, GRACE, String.class).strip())
                .matches()) {
            throw new IllegalStateException("The optimizer's " + GRACE
                    + " needs its unit, such as 30s: a bare number would be read as milliseconds");
        }
        this.grace = requireSetting(binder, GRACE, Duration.class);
        if (grace.isNegative()) {
            throw new IllegalStateException("The optimizer's " + GRACE + " is negative");
        }
    }

    /**
     * The optimizer's base URL, without the trailing slash it may be written with, which each
     * operation's path follows.
     *
     * @return the base URL
     */
    URI baseUrl() {
        return baseUrl;
    }

    /**
     * How long one call waits for its answer: the solve's limit, which runs from the start of the
     * search, plus the grace (BR-32, ADR-051).
     *
     * @param limit the job's limit
     * @return the call's timeout
     */
    Duration timeoutFor(SolveLimit limit) {
        return limit.duration().plus(grace);
    }

    private static URI parseHttpUrl(String value) {
        URI url;
        try {
            url = URI.create(value.strip());
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("The optimizer's " + BASE_URL + " is not a URL", malformed);
        }
        if (url.getScheme() == null || !HTTP_SCHEMES.contains(url.getScheme()) || url.getHost() == null) {
            throw new IllegalStateException("The optimizer's " + BASE_URL + " is not an http or https URL with a host");
        }
        String text = url.toString();
        return text.endsWith("/") ? URI.create(text.substring(0, text.length() - 1)) : url;
    }

    private static <T> T requireSetting(Binder binder, String key, Class<T> type) {
        return binder.bind(key, Bindable.of(type))
                .orElseThrow(() -> new IllegalStateException("The optimizer's " + key + " is missing or set empty"));
    }
}
