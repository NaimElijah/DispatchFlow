package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.orders.domain.MatchQuality;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * The cache's row holds an address and a point, and its key an address, but neither class is
 * {@code PersonalData}, so the ArchUnit redaction rule doesn't reach them: these pin their
 * redacting {@code toString}s.
 */
class GeocodeCacheEntryTest {

    private static final String ADDRESS = "רחוב הדוגמה 5 עיר הדוגמה";

    @Test
    void GivenARow_WhenPrinted_ThenNeitherItsAddressNorItsPointIsShown() {
        GeocodeCacheEntry entry = new GeocodeCacheEntry(
                ADDRESS,
                "esri",
                31.2345,
                34.5678,
                MatchQuality.EXACT,
                "PointAddress",
                99.0,
                Instant.parse("2026-12-20T08:00:00Z"));

        assertThat(entry.toString())
                .isEqualTo("GeocodeCacheEntry[redacted]")
                .doesNotContain(ADDRESS)
                .doesNotContain("31.2345")
                .doesNotContain("34.5678");
    }

    @Test
    void GivenAKey_WhenPrinted_ThenItsAddressIsNotShown() {
        assertThat(new GeocodeCacheKey(ADDRESS, "esri").toString())
                .isEqualTo("GeocodeCacheKey[redacted]")
                .doesNotContain(ADDRESS);
    }
}
