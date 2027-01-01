/**
 * Planning's solve workers (ADR-051, ADR-130, ADR-187): {@code SolveLaneWorkers} starts one virtual
 * thread for each lane that has a worker, the daily lane alone for now, and each runs {@code
 * RunSolveJob} in a loop. Once the recovery at startup is built (#205), {@code
 * RecoverSolveJobsAtStartup} runs first, in the same start.
 */
@NullMarked
package com.dispatchflow.planning.adapter.in.job;

import org.jspecify.annotations.NullMarked;
