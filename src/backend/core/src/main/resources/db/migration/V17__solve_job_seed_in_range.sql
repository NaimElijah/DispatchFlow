-- A solve's seed is 0 to 2,147,483,647, the range the optimization API takes (#198, ADR-112):
-- OR-Tools' random_seed is an int32, and numpy refuses a negative seed. The core drew any bigint
-- until now. No stored seed has reached a solver, since only a stand-in has answered a solve, so a
-- seed outside the range is brought into it by keeping its low 31 bits; the job keeps a seed it can
-- still be replayed with, which is all a seed is for (NFR-13).
UPDATE planning.solve_job
SET seed = seed & 2147483647
WHERE seed NOT BETWEEN 0 AND 2147483647;

ALTER TABLE planning.solve_job
    ADD CONSTRAINT solve_job_seed_in_range CHECK (seed BETWEEN 0 AND 2147483647);
