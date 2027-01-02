package com.dispatchflow.orders.adapter.out.geocoding.esri;

import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The client of Esri's ArcGIS geocoding service in stored mode, over HTTP (ADR-173 decision 1,
 * ADR-200): one {@code findAddressCandidates} call per lookup, mapped by {@link EsriCandidates}. It
 * calls the real Esri or the WireMock fake of it, whichever base URL it is given; it knows nothing
 * of the cache.
 *
 * <p>The call is a POST with a form body, the key in {@code Authorization: Bearer}, so no URL, trace
 * or proxy log holds the key or the address, and the address can't add parameters of its own. The
 * form holds the cut text as {@code SingleLine} and five fixed parameters; no other field of the
 * customer goes (NFR-288). {@code forStorage=true} goes on every call, since the answers are stored
 * (ADR-173 decision 1).
 *
 * <p>What comes back:
 *
 * <ul>
 *   <li>a 200 with candidates, in WGS 84: the mapped match, with Esri's answer type and score;
 *   <li>a 200 in WGS 84 with an empty {@code candidates} list: no match;
 *   <li>a timeout, no connection, a 429 or a 5xx: {@link GeocoderUnavailable}, logged at WARN, since
 *       Esri may answer later and the outbox retries (FR-64);
 *   <li>any other status, a 401 or 403 among them, a 200 whose body holds an {@code error} object, such
 *       as Esri's 498 for a bad key (ADR-200), or a body it can't read: {@link GeocoderUnavailable},
 *       logged at ERROR, since someone must act.
 * </ul>
 *
 * <p>A text over Esri's {@value #MOST_CHARACTERS} characters is never sent: Esri refuses it with a
 * 400 (ADR-200), and retrying it for 24 hours can't help. It answers no match, so the dispatcher
 * places the customer by hand (FR-63).
 *
 * <p>No line it logs holds the address, a point, the key or the URL. A failure's line holds only
 * the status, Esri's error code and a reason, with an exception's types and stack frames ({@link
 * ValueFreeException}); the line for a text too long holds only its number of characters. It adds
 * no retry and no throttle: the outbox retries, and Esri publishes no request limit (ADR-200).
 */
public final class EsriClient {

    /** The operation's path below the geocode server's base URL. */
    static final String OPERATION = "/findAddressCandidates";

    /** The longest {@code SingleLine} Esri accepts, in characters (ADR-200). */
    static final int MOST_CHARACTERS = 200;

    /** The spatial reference Esri must answer in: WGS 84 (ADR-200). */
    static final int WGS_84 = 4326;

    /** The most candidates a lookup asks for, and so the most stored geocodes it pays for (ADR-200). */
    static final int MAX_LOCATIONS = 2;

    /** The reason a failure carries when the connection or the whole answer didn't come in time. */
    static final String TIMEOUT = "timeout";

    /** The reason a failure carries when no connection opened or it broke, but for a timeout. */
    static final String UNREACHABLE = "unreachable";

    /**
     * The most bytes of an answer read. Two candidates take under 2 KiB, so an answer over this cap
     * isn't one of Esri's, and an unbounded read could exhaust the heap.
     */
    static final int MOST_BYTES = 64 * 1024;

    /** The reason a failure carries when the answer can't be read. */
    static final String UNREADABLE = "unreadable answer";

    private static final String BEARER = "Bearer ";

    /** The widest longitude, in degrees, either side of the prime meridian. */
    private static final double LONGITUDE_LIMIT = 180;

    /** The widest latitude, in degrees, either side of the equator. */
    private static final double LATITUDE_LIMIT = 90;

    /** The log line's fields. */
    private static final String STATUS = "status";

    private static final String ESRI_CODE = "esriCode";
    private static final String REASON = "reason";
    private static final String CHARACTERS = "characters";

    private static final Logger log = LoggerFactory.getLogger(EsriClient.class);

    private final URI operation;
    private final @Nullable String apiKey;
    private final RestClient restClient;
    private final JsonMapper mapper = JsonMapper.builder().build();

    /**
     * Creates the client.
     *
     * @param baseUrl the geocode server's base URL, Esri's or the fake's, which {@value #OPERATION}
     *     follows
     * @param apiKey the key sent as a bearer token, or null for the fake, which needs none
     * @param connectTimeout how long a connection may take to open
     * @param readTimeout how long a whole answer may take once the call is sent
     */
    public EsriClient(URI baseUrl, @Nullable String apiKey, Duration connectTimeout, Duration readTimeout) {
        String base = baseUrl.toString();
        this.operation = URI.create((base.endsWith("/") ? base.substring(0, base.length() - 1) : base) + OPERATION);
        this.apiKey = apiKey;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Objects.requireNonNull(connectTimeout, "connectTimeout"))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(httpClient);
        requests.setReadTimeout(Objects.requireNonNull(readTimeout, "readTimeout"));
        // Spring sends Accept-Encoding and inflates the answer by default, so an answer of a few
        // bytes could become far more than MOST_BYTES, all of which closing the response reads.
        requests.enableCompression(false);
        this.restClient = RestClient.builder().requestFactory(requests).build();
    }

    /**
     * Looks one cut address up.
     *
     * @param query the cut text, sent as {@code SingleLine}
     * @return the mapped match with Esri's answer type and score, or empty when Esri found none or the
     *     text is longer than Esri accepts
     * @throws GeocoderUnavailable when Esri can't be reached, refuses the call or answers what can't
     *     be read; its reason holds only a status, Esri's code or a word, never the address or the key
     */
    public Optional<ProviderAnswer> lookUp(GeocodeQuery query) {
        return EsriCandidates.toProviderAnswer(lookUpCandidates(query));
    }

    /**
     * Asks Esri for one cut address's candidates, before they are mapped. {@link #lookUp} is its
     * one caller in the product; the match-rate measurement calls it too, to read the second
     * candidate, which the mapped answer leaves out.
     *
     * @param query the cut text, sent as {@code SingleLine}
     * @return the candidates as Esri lists them (it is asked for at most {@value #MAX_LOCATIONS}),
     *     or none when Esri found none or the text is longer than Esri accepts
     * @throws GeocoderUnavailable as {@link #lookUp} does
     */
    List<EsriCandidate> lookUpCandidates(GeocodeQuery query) {
        int characters = query.text().codePointCount(0, query.text().length());
        if (characters > MOST_CHARACTERS) {
            log.atInfo()
                    .addKeyValue(CHARACTERS, characters)
                    .log("The address is too long for Esri, so it isn't looked up");
            return List.of();
        }
        Answer answer = send(query);
        if (answer.status() == HttpStatus.TOO_MANY_REQUESTS.value() || answer.status() >= 500) {
            // Busy or down is read from the status alone, so a large error page still logs as such.
            throw unavailable(log.atWarn(), "status " + answer.status(), answer.status(), null, null);
        }
        if (answer.body().length > MOST_BYTES) {
            throw unreadable(answer.status());
        }
        if (answer.status() != HttpStatus.OK.value()) {
            Integer code = findErrorCode(answer.body());
            throw unavailable(
                    log.atError(),
                    code == null ? "status " + answer.status() : "esri " + code,
                    answer.status(),
                    code,
                    null);
        }
        return parseCandidates(answer.body());
    }

    /** Sends the call, and reads the status and at most one byte past {@link #MOST_BYTES}. */
    private Answer send(GeocodeQuery query) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("SingleLine", query.text());
        form.add("sourceCountry", "ISR");
        form.add("outFields", "Addr_type,Score");
        form.add("maxLocations", Integer.toString(MAX_LOCATIONS));
        form.add("forStorage", "true");
        form.add("f", "json");
        try {
            return restClient
                    .post()
                    .uri(operation)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        if (apiKey != null) {
                            headers.set(HttpHeaders.AUTHORIZATION, BEARER + apiKey);
                        }
                    })
                    .body(form)
                    .exchange((request, response) -> new Answer(
                            response.getStatusCode().value(), response.getBody().readNBytes(MOST_BYTES + 1)));
        } catch (RestClientException failed) {
            String reason = isCausedBy(failed, HttpTimeoutException.class) ? TIMEOUT : UNREACHABLE;
            throw unavailable(log.atWarn(), reason, null, null, failed);
        }
    }

    /**
     * Reads the candidates of a 200's body, checking it against the shape the recorded calls showed
     * (ADR-200) and each point against WGS 84's range.
     *
     * @throws GeocoderUnavailable when the body holds an {@code error} object, can't be read, or puts a
     *     point out of range
     */
    private List<EsriCandidate> parseCandidates(byte[] body) {
        JsonNode root = parse(body);
        Integer code = findErrorCode(root);
        if (code != null) {
            throw unavailable(log.atError(), "esri " + code, HttpStatus.OK.value(), code, null);
        }
        JsonNode reference = root.path("spatialReference");
        boolean wgs84 = reference.path("wkid").asInt(0) == WGS_84
                || reference.path("latestWkid").asInt(0) == WGS_84;
        JsonNode listed = root.path("candidates");
        if (!wgs84 || !listed.isArray()) {
            throw unreadable();
        }
        List<EsriCandidate> read = new ArrayList<>();
        for (JsonNode candidate : listed.values()) {
            JsonNode location = candidate.path("location");
            JsonNode x = location.path("x");
            JsonNode y = location.path("y");
            JsonNode score = candidate.path("score");
            JsonNode addrType = candidate.path("attributes").path("Addr_type");
            if (!x.isNumber() || !y.isNumber() || !score.isNumber() || !addrType.isString()) {
                throw unreadable();
            }
            if (Math.abs(x.doubleValue()) > LONGITUDE_LIMIT || Math.abs(y.doubleValue()) > LATITUDE_LIMIT) {
                throw unreadable();
            }
            read.add(new EsriCandidate(x.doubleValue(), y.doubleValue(), score.doubleValue(), addrType.stringValue()));
        }
        return read;
    }

    /** Esri's error code, from a body that may not be JSON at all; null when it holds none. */
    private @Nullable Integer findErrorCode(byte[] body) {
        try {
            return findErrorCode(mapper.readTree(body));
        } catch (JacksonException notJson) {
            return null;
        }
    }

    private static @Nullable Integer findErrorCode(JsonNode root) {
        JsonNode code = root.path("error").path("code");
        return code.isInt() ? code.intValue() : null;
    }

    private JsonNode parse(byte[] body) {
        try {
            JsonNode root = mapper.readTree(body);
            if (!root.isObject()) {
                throw unreadable();
            }
            return root;
        } catch (JacksonException broken) {
            // The parser's message quotes the body, which holds the address: log no message.
            throw unavailable(log.atError(), UNREADABLE, HttpStatus.OK.value(), null, broken);
        }
    }

    private static GeocoderUnavailable unreadable() {
        return unreadable(HttpStatus.OK.value());
    }

    private static GeocoderUnavailable unreadable(int status) {
        return unavailable(log.atError(), UNREADABLE, status, null, null);
    }

    /** Logs one value-free line, and makes the failure the outbox retries. */
    private static GeocoderUnavailable unavailable(
            LoggingEventBuilder line,
            String reason,
            @Nullable Integer status,
            @Nullable Integer esriCode,
            @Nullable Throwable thrown) {
        LoggingEventBuilder built = line.addKeyValue(REASON, reason);
        if (status != null) {
            built = built.addKeyValue(STATUS, status);
        }
        if (esriCode != null) {
            built = built.addKeyValue(ESRI_CODE, esriCode);
        }
        if (thrown != null) {
            built = built.setCause(ValueFreeException.of(thrown));
        }
        built.log("Esri didn't answer the lookup");
        return new GeocoderUnavailable(reason);
    }

    private static boolean isCausedBy(Throwable thrown, Class<? extends Throwable> type) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    /** A status and the body, cut off past {@link #MOST_BYTES}, read before the call ends. */
    private record Answer(int status, byte[] body) {}
}
