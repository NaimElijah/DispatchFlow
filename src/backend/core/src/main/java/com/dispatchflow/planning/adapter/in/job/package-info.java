/**
 * Planning's solve workers (ADR-051, ADR-130, ADR-187): {@code SolveLaneWorkers} starts one per lane,
 * each running {@code RunSolveJob} on a virtual thread, once {@code RecoverSolveJobsAtStartup} has run
 * at startup, which #205 adds to the same start.
 */
@NullMarked
package com.dispatchflow.planning.adapter.in.job;

import org.jspecify.annotations.NullMarked;
