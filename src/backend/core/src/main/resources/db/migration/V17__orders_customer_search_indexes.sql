-- Indexes for the customer search (FR-134, FR-398, #196). The search matches a substring of the
-- name, the normalized address or the phone's digits with ILIKE/LIKE '%text%', which a trigram
-- index backs. pg_trgm is a trusted extension since PostgreSQL 13, so dispatchflow_owner, which has
-- CREATE on the database (ADR-145 decision 4), creates it without a superuser. The search is a
-- SELECT on orders.customer, which app already reads, so no grant changes.
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- The name and the normalized address match as text. An anonymized customer has neither, and a
-- NULL is not indexed, which is why the search also filters state <> 'ANONYMIZED'.
CREATE INDEX customer_name_trgm ON orders.customer USING gin (name gin_trgm_ops);
CREATE INDEX customer_normalized_address_trgm ON orders.customer USING gin (normalized_address gin_trgm_ops);

-- The phone matches on its digits, so the index is on the phone with its non-digits removed. The
-- search uses the same regexp_replace, so the planner can use this expression index. regexp_replace
-- is IMMUTABLE, which an expression index requires.
CREATE INDEX customer_phone_digits_trgm
    ON orders.customer USING gin (regexp_replace(phone, '\D', '', 'g') gin_trgm_ops);
