-- Test only: the places besides its *_known CHECK where the schema names a value of the ledger's
-- status, as the modules' migrations name an enum's values (ADR-183). EnumChecksIT reads each one to
-- prove that it reads such places at all. Every ledger passes the CHECK, since name is NOT NULL.
ALTER TABLE persistence_fixture.ledger
    ADD CONSTRAINT ledger_closed_is_named CHECK (status IS DISTINCT FROM 'CLOSED' OR name IS NOT NULL);

CREATE INDEX ledger_open_by_date ON persistence_fixture.ledger (booked_for) WHERE status = 'OPEN';

-- A copy of a ledger's status that no entity maps, tied to it by a foreign key, as
-- reporting.baseline.outcome is tied to reporting.baseline_outcome.outcome. Its default names a
-- status. No test writes a row.
ALTER TABLE persistence_fixture.ledger ADD CONSTRAINT ledger_id_status_unique UNIQUE (id, status);

CREATE TABLE persistence_fixture.ledger_status_copy (
    ledger_id uuid PRIMARY KEY,
    status text NOT NULL DEFAULT 'OPEN',
    FOREIGN KEY (ledger_id, status) REFERENCES persistence_fixture.ledger (id, status)
);

GRANT SELECT ON persistence_fixture.ledger_status_copy TO app;
