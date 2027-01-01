package com.dispatchflow.orders.adapter.in.job;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.time.LocalDate;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Works the geocoding outbox on a short fixed delay, under a fresh trace ID each run (FR-12, DL
 * §12). The delay is how soon a new customer is looked up, not FR-64's 15-minute retry spacing,
 * which the outbox applies to each request it has tried.
 *
 * <p>The schedule runs wherever {@code SchedulingConfiguration} turns scheduling on: in {@code dev}
 * and {@code just core-run}, never under {@code test}, where a test calls {@link
 * GeocodeCustomers#geocodeDue} itself. A run that fails is logged with no value (NFR-19), and the
 * next run tries again; the outbox keeps every request it hadn't finished.
 *
 * <p>It assumes one core instance, as the event registry's retries do. A claim's row locks end when
 * the claim commits, before its lookups, so a second instance would skip only the requests a claim
 * is still taking; it is kept from claiming one twice by the request's 15 minutes between tries,
 * which a run of at most {@code GeocodeCustomersChange.REQUESTS_PER_RUN} requests ends well within
 * (ADR-213).
 */
@Component
public final class GeocodeCustomersSchedule {

    /** How long after one run ends the next starts, in seconds. */
    static final long POLL_DELAY_SECONDS = 10;

    /** The step the job's audit records and log lines name. */
    static final String STEP = "geocodeCustomers";

    private static final Logger log = LoggerFactory.getLogger(GeocodeCustomersSchedule.class);

    private final GeocodeCustomers geocodeCustomers;

    // The last Israel day the cap was warned of, so a day at its cap warns once, not every run.
    private final AtomicReference<@Nullable LocalDate> warnedOn = new AtomicReference<>();

    /**
     * Creates the schedule.
     *
     * @param geocodeCustomers the geocoding job
     */
    GeocodeCustomersSchedule(GeocodeCustomers geocodeCustomers) {
        this.geocodeCustomers = Objects.requireNonNull(geocodeCustomers, "geocodeCustomers");
    }

    /**
     * Runs the job once, and logs how many requests it answered or gave up on, when any, and one
     * WARN on the first run of an Israel day that finds the day's lookups used up (NFR-135).
     */
    @Scheduled(fixedDelay = POLL_DELAY_SECONDS, timeUnit = TimeUnit.SECONDS)
    public void geocodeDue() {
        String traceId = TraceIds.generate();
        try (MDC.MDCCloseable ignored = MDC.putCloseable(Problems.TRACE_ID, traceId)) {
            runOnce(traceId);
        }
    }

    private void runOnce(String traceId) {
        try {
            GeocodeCustomers.Run run = geocodeCustomers.geocodeDue(CallContext.serverStep(STEP, traceId));
            if (run.finishedCount() > 0) {
                log.atInfo()
                        .addKeyValue("finished", run.finishedCount())
                        .log("Geocoding requests answered or given up on");
            }
            run.capReachedOn().ifPresent(this::warnOnce);
        } catch (RuntimeException failed) {
            // The next run tries again; an exception's message may quote a row, so only its type is logged.
            log.atError()
                    .addKeyValue("exception", failed.getClass().getSimpleName())
                    .setCause(ValueFreeException.of(failed))
                    .log("A geocoding run failed");
        }
    }

    private void warnOnce(LocalDate day) {
        if (!day.equals(warnedOn.getAndSet(day))) {
            log.atWarn()
                    .addKeyValue("day", day.toString())
                    .log("The day's geocoding lookups are used up; the rest wait for the next Israel day");
        }
    }
}
