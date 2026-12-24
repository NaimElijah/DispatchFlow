-- A record of a change to a date's roster names the roster, whose row holds the date, so the trail says
-- which date was changed (#467, ADR-220, NFR-93). The kinds a record may name gain DAY_ROSTER; every
-- stored row holds one of the other 14, so the check holds for them as it is added.
ALTER TABLE audit.audit_record_named_record
    DROP CONSTRAINT audit_record_named_record_kind_known,
    ADD CONSTRAINT audit_record_named_record_kind_known CHECK (kind IN (
        'ACCOUNT', 'SESSION', 'DEPOT', 'VEHICLE', 'CUSTOMER', 'ORDER', 'IMPORT_BATCH', 'PLAN', 'ROUTE', 'STOP',
        'JOB', 'PROPOSAL', 'ALERT', 'RATING_REQUEST', 'DAY_ROSTER'));
