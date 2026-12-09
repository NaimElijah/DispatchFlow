-- Test only: a CHECK on the ledger's shape that names one of its status's values, as many of the
-- modules' CHECKs name a value of an enum (ADR-183). EnumChecksIT reads it to prove that it reads
-- such CHECKs at all. Every ledger passes it, since name is NOT NULL.
ALTER TABLE persistence_fixture.ledger
    ADD CONSTRAINT ledger_closed_is_named CHECK (status IS DISTINCT FROM 'CLOSED' OR name IS NOT NULL);
