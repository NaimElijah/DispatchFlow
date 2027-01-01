/**
 * The use cases of Planning's {@code SolveJob} aggregate (DL §4.4, §6.2, §9.2, §12, ADR-051):
 * requesting a re-optimization, the lane worker that runs each job, the queue watchdog, startup
 * recovery, and the progress query.
 *
 * <p>A job has writers that race: its worker and, once they are built, the watchdog, startup
 * recovery and the midnight job. The version check refuses the one that loses, which never retries
 * its change: it reads the job again, and stops when the winner ended it (DL §11).
 */
@NullMarked
package com.dispatchflow.planning.application.service.solvejob;

import org.jspecify.annotations.NullMarked;
