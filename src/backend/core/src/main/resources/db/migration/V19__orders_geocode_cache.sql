-- The geocode cache (FR-13, ADR-085, ADR-173 decision 3): one row per provider's answer for one cut
-- address text, the normalized address with its apartment, floor, entrance and code details removed,
-- so one building shares one row (NFR-288). The provider names the geocoder that answered, esri or
-- esri-fake, so an answer the fake gave is never served once Esri is selected. Only found answers are
-- kept. Beside our match quality it keeps the provider's own answer type and score, so #175 can map
-- cached answers again without paying for them; the score is nullable, as a provider may give none.
-- address_norm, lat and lon are personal data (NFR-19), which the data inventory lists (ADR-181).
-- It is an adapter table, mapped by an entity with no version (ADR-204). last_used_at is the last
-- lookup that read the row, from which an entry unused for a year will be deleted (NFR-259, ADR-075);
-- that deletion is built later, so nothing deletes a row yet.
CREATE TABLE orders.geocode_cache (
    address_norm text NOT NULL,
    provider text NOT NULL,
    lat double precision NOT NULL,
    lon double precision NOT NULL,
    quality text NOT NULL,
    answer_type text NOT NULL,
    answer_score double precision,
    fetched_at timestamptz NOT NULL,
    last_used_at timestamptz NOT NULL,
    CONSTRAINT geocode_cache_pkey PRIMARY KEY (address_norm, provider),
    CONSTRAINT geocode_cache_quality_known CHECK (quality IN ('EXACT', 'PARTIAL', 'AMBIGUOUS')),
    CONSTRAINT geocode_cache_point_in_range CHECK (lat BETWEEN -90 AND 90 AND lon BETWEEN -180 AND 180),
    CONSTRAINT geocode_cache_used_after_fetched CHECK (last_used_at >= fetched_at)
);

-- A lookup adds a row and moves its last use; nothing deletes one until retention is built.
GRANT SELECT, INSERT, UPDATE ON orders.geocode_cache TO app;
