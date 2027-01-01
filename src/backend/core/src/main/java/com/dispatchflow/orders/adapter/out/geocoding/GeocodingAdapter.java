package com.dispatchflow.orders.adapter.out.geocoding;

import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriClient;
import com.dispatchflow.orders.adapter.out.geocoding.esri.EsriProperties;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeCache;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeQuery;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.ProviderAnswer;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.application.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Customers &amp; Orders' {@link Geocoder}: Esri in stored mode, behind the cache (ADR-085, ADR-173).
 * It asks Esri alone, the real one or its fake as {@link GeocoderProperties} picks. Once the
 * Nominatim fallback is built, a composite asks Nominatim too (ADR-173 decisions 5 and 8).
 *
 * <p>A lookup cuts the address's door details first, before the cache is read and before Esri is
 * asked ({@link AddressDetails}, NFR-288). An address that held only door details answers no match
 * without either. A cached answer is served and its use recorded; otherwise Esri is asked, and a
 * found answer is kept with Esri's answer type and score. A miss and a failure are never kept. A
 * failure throws {@code GeocoderUnavailable}, and the geocoding job then leaves the request in the
 * outbox of addresses waiting for a lookup, to try again (FR-64).
 */
@Component
final class GeocodingAdapter implements Geocoder {

    private final GeocodeCache cache;
    private final Clock clock;
    private final EsriClient esri;
    private final String provider;

    /**
     * Creates the adapter, calling the geocoder the mode picks.
     *
     * @param cache the cache of geocoded addresses
     * @param clock the time each use and answer is recorded at
     * @param geocoder which geocoder to call, already checked
     * @param esri Esri's timeouts
     */
    GeocodingAdapter(GeocodeCache cache, Clock clock, GeocoderProperties geocoder, EsriProperties esri) {
        this.cache = cache;
        this.clock = clock;
        this.esri = new EsriClient(geocoder.baseUrl(), geocoder.apiKey(), esri.connectTimeout(), esri.readTimeout());
        this.provider = geocoder.provider();
    }

    @Override
    public Optional<GeocodeMatch> lookUp(NormalizedAddress address) {
        Optional<GeocodeQuery> query = AddressDetails.withoutDoorDetails(address);
        if (query.isEmpty()) {
            return Optional.empty();
        }
        Optional<GeocodeMatch> cached = cache.findAndMarkUsed(query.get(), provider, clock.now());
        if (cached.isPresent()) {
            return cached;
        }
        Optional<ProviderAnswer> answer = esri.lookUp(query.get());
        if (answer.isPresent()) {
            Instant fetchedAt = clock.now();
            cache.store(query.get(), provider, answer.get(), fetchedAt);
        }
        return answer.map(ProviderAnswer::match);
    }

    /**
     * Deletes every cache entry that no lookup has used since an instant (NFR-259, ADR-075).
     *
     * <p>To Be Implemented.
     *
     * @param cutoff the instant an entry's last use must predate to be deleted
     * @return never
     * @throws UnsupportedOperationException always
     */
    @Override
    public int forgetUnusedSince(Instant cutoff) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
