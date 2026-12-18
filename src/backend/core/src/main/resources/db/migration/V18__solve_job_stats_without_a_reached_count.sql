-- A failed answer's stats have no count to replay the search by, since the search returned nothing
-- (#156, #198), so a job keeps its stats with or without one. V15 required all four stats columns
-- together; now the solver version and the search time go together, and the replay count's two
-- columns go together and only with them. A succeeded daily job keeps its count, so its solution
-- can be replayed (NFR-13), as SolveJob.succeed requires.
ALTER TABLE planning.solve_job
    DROP CONSTRAINT solve_job_stats_whole,
    ADD CONSTRAINT solve_job_stats_whole CHECK (num_nonnulls(solver_version, search_time) IN (0, 2)),
    ADD CONSTRAINT solve_job_reached_whole CHECK (num_nonnulls(reached_counted, reached_count) IN (0, 2)),
    ADD CONSTRAINT solve_job_reached_only_with_stats CHECK (reached_count IS NULL OR solver_version IS NOT NULL),
    ADD CONSTRAINT solve_job_succeeded_daily_has_reached CHECK (
        NOT (lane = 'DAILY' AND phase = 'SUCCEEDED') OR reached_count IS NOT NULL);
