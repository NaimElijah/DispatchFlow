-- A confirmed import's rejected rows (FR-204, FR-414, ADR-172): an import writes its valid rows and
-- leaves the rest out, so the confirmed batch keeps each rejected row's number and every reason, in
-- row order (ADR-127 decision 3), for the dispatcher to read again. It keeps none of the row's
-- contents, so no column holds a personal value: the reasons are errors, which never hold text
-- (ADR-106), as JSON text (ADR-127 decision 7), so they hold IDs, dates and codes only, as the event
-- publication table does. An AmbiguousAddress holds customer IDs, and a customer ID stops pointing to
-- anyone once the customer is anonymized (NFR-260). A row's number counts the header as row 1, so a
-- data row is 2 or more (FR-412). The rows are kept with the batch, which is never deleted, and
-- positions start at 0 (V10).
CREATE TABLE orders.import_rejected_row (
    import_batch_id uuid NOT NULL REFERENCES orders.import_batch (id),
    position integer NOT NULL,
    row_number integer NOT NULL,
    errors text NOT NULL,
    CONSTRAINT import_rejected_row_number_after_header CHECK (row_number >= 2),
    CONSTRAINT import_rejected_row_not_negative CHECK (position >= 0),
    CONSTRAINT import_rejected_row_position UNIQUE (import_batch_id, position) DEFERRABLE INITIALLY DEFERRED
);

-- Appended once, when the import is confirmed, and kept as written (V11's groups).
GRANT SELECT, INSERT ON orders.import_rejected_row TO app;
