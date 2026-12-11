-- A solve job records how its search went (NFR-11, ADR-187): a succeeded daily job keeps its
-- objective's seven terms, as a proposal keeps a re-optimization's (V8), and the search's stats; a
-- failed job keeps the stats when the optimizer answered. Which phase holds which is checked here,
-- as V8 checks each phase's times, and by the job's load check: a re-optimization keeps stats as a
-- failed or succeeded job of either lane may, so its ticket needs no migration for them. The terms
-- and the search time are nanoseconds in a bigint (ADR-127); the stats replay the search under the
-- budget it reached (NFR-13). The terms may be any whole number, as a proposal's are. No column
-- holds a personal value.
ALTER TABLE planning.solve_job
    ADD COLUMN objective_travel bigint,
    ADD COLUMN objective_drops bigint,
    ADD COLUMN objective_door_window bigint,
    ADD COLUMN objective_fixed_vehicles bigint,
    ADD COLUMN objective_lateness bigint,
    ADD COLUMN objective_orphaned_stops bigint,
    ADD COLUMN objective_moved_stops bigint,
    ADD COLUMN solver_version text,
    ADD COLUMN reached_counted text,
    ADD COLUMN reached_count bigint,
    ADD COLUMN search_time bigint,
    ADD CONSTRAINT solve_job_reached_counted_known CHECK (reached_counted IN ('ITERATIONS', 'SOLUTIONS')),
    ADD CONSTRAINT solve_job_objective_whole CHECK (
        num_nonnulls(
            objective_travel, objective_drops, objective_door_window, objective_fixed_vehicles,
            objective_lateness, objective_orphaned_stops, objective_moved_stops) IN (0, 7)),
    ADD CONSTRAINT solve_job_stats_whole CHECK (
        num_nonnulls(solver_version, reached_counted, reached_count, search_time) IN (0, 4)),
    ADD CONSTRAINT solve_job_reached_count_not_negative CHECK (reached_count >= 0),
    ADD CONSTRAINT solve_job_search_time_not_negative CHECK (search_time >= 0),
    ADD CONSTRAINT solve_job_objective_only_when_daily_succeeded CHECK (
        (lane = 'DAILY' AND phase = 'SUCCEEDED') = (objective_travel IS NOT NULL)),
    ADD CONSTRAINT solve_job_succeeded_daily_has_stats CHECK (
        NOT (lane = 'DAILY' AND phase = 'SUCCEEDED') OR solver_version IS NOT NULL),
    ADD CONSTRAINT solve_job_stats_only_once_ended CHECK (
        phase IN ('SUCCEEDED', 'FAILED') OR solver_version IS NULL);

-- One queued or started daily job per plan, for a write that went past the plan's status and the
-- lane's lock, as solve_job_one_reoptimization_per_plan is for BR-38. The adapter lets its violation
-- through as the bug it would be.
CREATE UNIQUE INDEX solve_job_one_daily_per_plan ON planning.solve_job (plan_id)
    WHERE lane = 'DAILY' AND phase IN ('QUEUED', 'BUILDING_MATRIX', 'RUNNING');

-- planned_stop_order_once's index leads with plan_id, so it serves a plan's load of its stops, and this
-- one only cost a write per stop. #252 left it for the next planning migration.
DROP INDEX planning.planned_stop_by_plan;
