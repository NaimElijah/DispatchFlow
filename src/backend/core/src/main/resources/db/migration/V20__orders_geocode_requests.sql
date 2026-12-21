-- The geocoding outbox (FR-12, FR-64, DL §6.1, DL §12): a customer's registration, or an import's
-- confirmation, writes a request in its own transaction, and the geocoding job claims the due ones,
-- asks the geocoder outside any transaction, and deletes each once it is answered or given up on.
-- A request is named by its customer, its address and when it was made, which stay unique. tried_at
-- is the job's last try, from which the next comes due 15 minutes later (FR-64); null until the first.
-- address_norm, the normalized address, is personal data (NFR-19), which the data inventory lists
-- (ADR-181). It is an adapter table, mapped by an entity with no version (ADR-204).
CREATE TABLE orders.geocode_request (
    id uuid PRIMARY KEY,
    customer_id uuid NOT NULL REFERENCES orders.customer (id),
    address_norm text NOT NULL,
    requested_at timestamptz NOT NULL,
    tried_at timestamptz,
    CONSTRAINT geocode_request_once UNIQUE (customer_id, address_norm, requested_at),
    CONSTRAINT geocode_request_tried_after_requested CHECK (tried_at IS NULL OR tried_at >= requested_at)
);

-- The job claims the oldest requests first.
CREATE INDEX geocode_request_requested_at ON orders.geocode_request (requested_at);

-- How many requests the job claimed on each Israel day, which NFR-135 caps at 1,000. An adapter table
-- of no personal data, written by one atomic upsert in native SQL (ADR-204 decision 8).
CREATE TABLE orders.geocode_tries (
    day date PRIMARY KEY,
    tried integer NOT NULL,
    CONSTRAINT geocode_tries_not_negative CHECK (tried >= 0)
);

-- The job adds, claims and deletes requests; it adds and moves a day's count and deletes none.
GRANT SELECT, INSERT, UPDATE, DELETE ON orders.geocode_request TO app;
GRANT SELECT, INSERT, UPDATE ON orders.geocode_tries TO app;
