-- A failed answer's stats have no count to replay the search by, since the search returned nothing
-- (#156, #198), so a job keeps its stats with or without one (ADR-196). V15 required all four stats
-- columns together; now the solver version and the search time go together, and the replay count's
-- two columns go together and only with them. A job that kept a solution, a succeeded daily job, or
-- refused one, a validator's rejection or an unhonoured lock, keeps its count, so the solution can be
-- replayed (NFR-13), as SolveJob.succeed and SolveJob.fail require.
ALTER TABLE planning.solve_job
    DROP CONSTRAINT solve_job_stats_whole,
    ADD CONSTRAINT solve_job_stats_whole CHECK (num_nonnulls(solver_version, search_time) IN (0, 2)),
    ADD CONSTRAINT solve_job_reached_whole CHECK (num_nonnulls(reached_counted, reached_count) IN (0, 2)),
    ADD CONSTRAINT solve_job_reached_only_with_stats CHECK (reached_count IS NULL OR solver_version IS NOT NULL),
    ADD CONSTRAINT solve_job_succeeded_daily_has_reached CHECK (
        NOT (lane = 'DAILY' AND phase = 'SUCCEEDED') OR reached_count IS NOT NULL),
    ADD CONSTRAINT solve_job_refused_solution_has_reached CHECK (
        failure_reason NOT IN ('VALIDATOR_REJECTED', 'LOCK_NOT_HONOURED')
        OR solver_version IS NULL
        OR reached_count IS NOT NULL);
