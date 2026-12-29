-- Each plan's stored travel matrix (BR-37, ADR-052, ADR-231): one row per plan, holding the matrix its
-- latest successful solve was built with, so a second solve over the same locations reuses it. It is
-- an adapter table, mapped by an entity with the plan's ID as its key and no version (ADR-204).
-- job_id names the job that built it; jobs are never deleted, so no foreign key guards it either way.
-- locations_hash is the SHA-256 of the locations, 32 bytes, by which a caller's list finds the matrix.
-- locations is a jsonb array of [latitude, longitude] pairs: customers' points, personal data (NFR-19)
-- that the data inventory lists (ADR-181). Retention, which is built later, empties it 90 days after
-- the plan's date and keeps the hash and the numbers (ADR-121 decision 8). seconds and metres are each
-- the JDK's Deflate of little-endian int32 values in row-major order, -1 for no route (ADR-231).
CREATE TABLE planning.plan_matrix (
    plan_id uuid NOT NULL,
    job_id uuid NOT NULL,
    locations_hash bytea NOT NULL,
    locations jsonb,
    seconds bytea NOT NULL,
    metres bytea NOT NULL,
    CONSTRAINT plan_matrix_pkey PRIMARY KEY (plan_id),
    CONSTRAINT plan_matrix_plan_fkey FOREIGN KEY (plan_id) REFERENCES planning.plan (id),
    CONSTRAINT plan_matrix_hash_is_sha256 CHECK (octet_length(locations_hash) = 32),
    CONSTRAINT plan_matrix_locations_are_a_list CHECK (locations IS NULL OR jsonb_typeof(locations) = 'array'),
    CONSTRAINT plan_matrix_parts_are_not_empty CHECK (octet_length(seconds) > 0 AND octet_length(metres) > 0)
);

-- A successful solve adds or replaces its plan's row; retention, when built, empties its locations.
-- Plans are never deleted (DL §9.7), so neither is a row.
GRANT SELECT, INSERT, UPDATE ON planning.plan_matrix TO app;
