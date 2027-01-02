package com.dispatchflow.orders.adapter.in.schedule;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviews;
import com.dispatchflow.orders.application.service.importbatch.PreviewsNotExpired;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the import previews' sweep at the top of every hour in {@code Asia/Jerusalem}, under a fresh
 * trace ID each run (FR-399, NFR-31, ADR-086, TS §6 <i>Schedules</i>). A preview is due an hour
 * after it was made, so its rows are gone within two hours of the preview, unless a run fails or
 * has to skip it.
 *
 * <p>The schedule runs wherever {@code SchedulingConfiguration} turns scheduling on: in {@code dev}
 * and {@code just core-run}, never under {@code test}, where a test calls {@link #expireDue} itself.
 * A run that fails is logged with no value (NFR-19): one ERROR line for each preview the sweep
 * couldn't expire, naming its ID and its own cause's type, so whoever is called can find it; and
 * one ERROR line with the exception's type when the run fails as a whole, such as on the listing.
 * The next run tries again.
 *
 * <p>A second run of one hour, such as ADR-066's second delivery, or a second core instance expires
 * no preview twice: the sweep skips a preview another run expired first.
 */
@Component
public final class ExpireImportPreviewsSchedule {

    /** Every hour, on the hour (ADR-086). */
    static final String HOURLY = "0 0 * * * *";

    /** The zone of every schedule (ADR-088); an annotation takes a constant, not {@code IsraelDateTime.ZONE}. */
    static final String ZONE = "Asia/Jerusalem";

    /** The step the audit records name; no log line does, but both carry the run's trace ID. */
    static final String STEP = "expireImportPreviews";

    private static final Logger log = LoggerFactory.getLogger(ExpireImportPreviewsSchedule.class);

    private final ExpireImportPreviews expireImportPreviews;

    /**
     * Creates the schedule.
     *
     * @param expireImportPreviews the sweep
     */
    ExpireImportPreviewsSchedule(ExpireImportPreviews expireImportPreviews) {
        this.expireImportPreviews = Objects.requireNonNull(expireImportPreviews, "expireImportPreviews");
    }

    /** Runs the sweep once, and logs how many previews it expired, when any. */
    @Scheduled(cron = HOURLY, zone = ZONE)
    public void expireDue() {
        String traceId = TraceIds.generate();
        try (MDC.MDCCloseable ignored = MDC.putCloseable(Problems.TRACE_ID, traceId)) {
            runOnce(traceId);
        }
    }

    private void runOnce(String traceId) {
        try {
            logExpired(expireImportPreviews.expireDue(CallContext.serverStep(STEP, traceId)));
        } catch (PreviewsNotExpired partly) {
            logExpired(partly.expiredCount());
            for (PreviewsNotExpired.Failure failure : partly.failures()) {
                log.atError()
                        .addKeyValue("importId", failure.batch().value().toString())
                        .addKeyValue("exception", failure.cause().getClass().getSimpleName())
                        .setCause(ValueFreeException.of(failure.cause()))
                        .log("An import preview could not be expired");
            }
        } catch (RuntimeException failed) {
            // The next run tries again. An exception's message may quote a row, so only the types
            // and stack frames are logged.
            log.atError()
                    .addKeyValue("exception", failed.getClass().getSimpleName())
                    .setCause(ValueFreeException.of(failed))
                    .log("The import previews' sweep failed");
        }
    }

    private static void logExpired(int expired) {
        if (expired > 0) {
            log.atInfo().addKeyValue("expired", expired).log("Import previews expired");
        }
    }
}
