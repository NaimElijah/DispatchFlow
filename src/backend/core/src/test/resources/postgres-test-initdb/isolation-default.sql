-- The tests' database defaults to REPEATABLE READ, unlike PostgreSQL's own READ COMMITTED, so a
-- pool that failed to pin READ COMMITTED on its own sessions would run the tests at the wrong
-- level and fail them (ADR-162). The entrypoint runs this as the superuser, in the tests' database.
DO $$
BEGIN
    EXECUTE pg_catalog.format(
        'ALTER DATABASE %I SET default_transaction_isolation = %L',
        pg_catalog.current_database(),
        'repeatable read');
END
$$;
