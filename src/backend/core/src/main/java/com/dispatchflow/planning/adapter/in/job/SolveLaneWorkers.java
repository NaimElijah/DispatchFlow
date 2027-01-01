package com.dispatchflow.planning.adapter.in.job;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJob;
import com.dispatchflow.planning.application.service.solvejob.SolveJobDefect;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

/**
 * Planning's solve workers: one virtual thread for each lane in {@link #LANES}, each running {@link
 * RunSolveJob#runNext} in a loop, one job at a time (ADR-051, ADR-187 decision 1). After a job it
 * claims the next at once; an empty lane pauses it for {@link #IDLE_PAUSE}, so a job queued on an
 * idle lane is claimed within a second (ADR-187 decision 3). Only the daily lane has a worker until
 * re-optimization is built.
 *
 * <p>It is an {@link ApplicationRunner}, as a startup step is (ADR-133): the threads start once the
 * context has started. Once the recovery at startup is built (#205), it runs first in the same
 * {@link #run}, so that no job is claimed before an interrupted one is failed (BR-74). Not
 * {@code @Scheduled}: a solve would hold one of the scheduler's two threads (ADR-213) for its whole
 * length, and the watchdog and the other jobs would share the one left.
 *
 * <p>On shutdown, {@link #destroy} stops each loop, interrupts its thread and waits for it up to
 * {@link #STOP_WAIT}. The step it cuts short fails its job as <em>interrupted</em> where it can
 * still write, and is logged at WARN, since a deploy is no defect. A job it can't fail stays
 * started, and its plan <em>solving</em>: failing it is the startup recovery's work, once that is
 * built (#205).
 *
 * <p>Each step runs under a fresh trace ID, which its log lines and its audit records share
 * (ADR-140 decision 8): it goes into the MDC and into the step's {@code CallContext}. A {@link
 * SolveJobDefect} is logged at ERROR with the job's ID, and the optimizer's code for a refused
 * request. Any other exception or {@link AssertionError}, with no job to name, such as the database
 * being unreachable at the claim, pauses the loop for {@link #FAILURE_PAUSE}, so an outage logs a
 * line every 30 seconds, not every second. Any other {@link Error} that leaves a step ends its
 * worker, which is logged at ERROR with the lane, so the lane's stop is seen; the core must restart
 * to run that lane again. Every line carries the exception value-free: its types and stack frames,
 * never a message, which may quote what a request held (NFR-19, ADR-170, ADR-187 decision 5).
 *
 * <p>The property {@link #ENABLED} turns it off: the integration tests do, so no worker claims the
 * jobs a test queued (ADR-187 decision 2), and they call {@code runNext} themselves.
 */
@Component
@ConditionalOnBooleanProperty(name = SolveLaneWorkers.ENABLED, matchIfMissing = true)
class SolveLaneWorkers implements ApplicationRunner, DisposableBean {

    /** The property that turns the workers off; on unless set false. */
    static final String ENABLED = "dispatchflow.solve-worker.enabled";

    /**
     * The worker's name in the audit trail. The record of each phase change it makes carries it as
     * the operation.
     */
    static final String STEP = "runSolveJob";

    /** The lanes that have a worker: the daily one, until the re-optimization's is built. */
    static final List<Lane> LANES = List.of(Lane.DAILY);

    /** How long a worker waits before it looks at an empty lane again (ADR-187 decision 3). */
    static final Duration IDLE_PAUSE = Duration.ofSeconds(1);

    /** How long a worker waits after a step failed with no job to name (ADR-187 decision 3). */
    static final Duration FAILURE_PAUSE = Duration.ofSeconds(30);

    /** How long shutdown waits for each worker's thread to end. */
    static final Duration STOP_WAIT = Duration.ofSeconds(5);

    /** The log line's field for the job a defect stopped. */
    static final String JOB = "job";

    /** The log line's field for the code the optimizer refused a request with. */
    static final String CODE = "code";

    /**
     * The log field for the lane: one whose step failed with no job to name, or whose worker
     * stopped.
     */
    static final String LANE = "lane";

    /** The log line's field for the failure's own type, which the line's exception only mirrors. */
    static final String EXCEPTION = "exception";

    private static final Logger log = LoggerFactory.getLogger(SolveLaneWorkers.class);

    private final RunSolveJob runSolveJob;
    private final Pause pause;
    private final List<Thread> threads = new CopyOnWriteArrayList<>();
    private volatile boolean running = true;

    /**
     * Creates the workers, which pause with {@link Thread#sleep}.
     *
     * @param runSolveJob the worker step
     */
    @Autowired
    SolveLaneWorkers(RunSolveJob runSolveJob) {
        this(runSolveJob, Thread::sleep);
    }

    /**
     * Creates the workers with their way of pausing, which a test replaces so it never sleeps.
     *
     * @param runSolveJob the worker step
     * @param pause how a worker waits
     */
    SolveLaneWorkers(RunSolveJob runSolveJob, Pause pause) {
        this.runSolveJob = Objects.requireNonNull(runSolveJob, "runSolveJob");
        this.pause = Objects.requireNonNull(pause, "pause");
    }

    /**
     * Starts one worker per lane.
     *
     * @param arguments the core's arguments, which the workers don't read
     */
    @Override
    public void run(ApplicationArguments arguments) {
        for (Lane lane : LANES) {
            threads.add(Thread.ofVirtual()
                    .name("solve-worker-" + lane.name().toLowerCase(Locale.ROOT))
                    .uncaughtExceptionHandler((worker, stopped) -> logStopped(lane, stopped))
                    .start(() -> runJobsUntilStopped(lane)));
        }
    }

    /**
     * Stops every worker: each ends its loop, its thread is interrupted, and shutdown waits for it
     * up to {@link #STOP_WAIT}.
     */
    @Override
    public void destroy() {
        running = false;
        threads.forEach(Thread::interrupt);
        for (Thread thread : threads) {
            try {
                thread.join(STOP_WAIT);
            } catch (InterruptedException stopping) {
                // Shutdown itself was interrupted: keep the flag for whoever stops next, and stop
                // waiting.
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * Logs a worker that an {@link Error} ended, which the JDK would otherwise print, messages and
     * all, to the standard error stream.
     */
    private static void logStopped(Lane lane, Throwable stopped) {
        log.atError()
                .addKeyValue(LANE, lane.name())
                .addKeyValue(EXCEPTION, stopped.getClass().getSimpleName())
                .setCause(ValueFreeException.of(stopped))
                .log("A solve lane's worker stopped");
    }

    /** A worker's loop: a step, then the pause it asks for, until it is stopped. */
    private void runJobsUntilStopped(Lane lane) {
        while (running) {
            Duration wait = runNextJob(lane);
            if (wait.isZero()) {
                continue;
            }
            try {
                pause.pause(wait);
            } catch (InterruptedException stopping) {
                // Only destroy interrupts a worker; the loop's flag already says to stop.
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * Runs the lane's next job once, under a fresh trace ID, and logs what stopped it.
     *
     * @param lane the lane
     * @return how long to wait before the next step: none after a job, {@link #IDLE_PAUSE} when the
     *     lane was empty, {@link #FAILURE_PAUSE} after a failure that names no job
     */
    Duration runNextJob(Lane lane) {
        String traceId = TraceIds.generate();
        try (MDC.MDCCloseable ignored = MDC.putCloseable(Problems.TRACE_ID, traceId)) {
            return runNextJobInTrace(lane, traceId);
        }
    }

    private Duration runNextJobInTrace(Lane lane, String traceId) {
        try {
            boolean ran = runSolveJob.runNext(lane, CallContext.serverStep(STEP, traceId));
            return ran ? Duration.ZERO : IDLE_PAUSE;
        } catch (SolveJobDefect defect) {
            // Once shutdown has begun, a step it cut short is no defect of the core's.
            boolean cutShort = !running;
            // A defect always has its cause: what stopped the job, or the optimizer's refusal.
            Throwable cause = Objects.requireNonNullElse(defect.getCause(), defect);
            LoggingEventBuilder line = (cutShort ? log.atWarn() : log.atError())
                    .addKeyValue(JOB, defect.job().value())
                    .addKeyValue(EXCEPTION, cause.getClass().getSimpleName());
            if (cause instanceof OptimizerRefusedRequest refused) {
                line = line.addKeyValue(CODE, refused.code());
            }
            line.setCause(ValueFreeException.of(defect))
                    .log(
                            cutShort
                                    ? "A solve job was cut short by the core's shutdown"
                                    : "A solve job stopped on a defect");
            return Duration.ZERO;
        } catch (RuntimeException | AssertionError failed) {
            boolean cutShort = !running;
            (cutShort ? log.atWarn() : log.atError())
                    .addKeyValue(LANE, lane.name())
                    .addKeyValue(EXCEPTION, failed.getClass().getSimpleName())
                    .setCause(ValueFreeException.of(failed))
                    .log("A solve worker's step failed");
            return FAILURE_PAUSE;
        }
    }

    /** How a worker waits between steps. */
    @FunctionalInterface
    interface Pause {

        /**
         * Waits.
         *
         * @param duration how long
         * @throws InterruptedException when the worker is stopped meanwhile
         */
        void pause(Duration duration) throws InterruptedException;
    }
}
