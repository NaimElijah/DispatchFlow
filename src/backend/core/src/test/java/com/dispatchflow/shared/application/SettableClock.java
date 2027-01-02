package com.dispatchflow.shared.application;

import com.dispatchflow.shared.IsraelDateTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.annotation.Primary;

/**
 * The {@link Clock} every {@code *IT} under {@code @IntegrationTest} runs on, in place of the
 * system's (TS §2.1 rule 3): it stands at {@link #START} and moves only when a test calls {@link
 * #advanceBy}, such as past an import preview's hour. It is a {@code @Primary} bean, which
 * {@code @IntegrationTest} imports itself. {@code TestcontainersConfiguration} doesn't import it,
 * because {@code just core-run} loads that class too and runs on the system's clock. {@code
 * SettableClockReset} puts the clock back at {@link #START} before each test, since the tests that
 * share a cached context share one clock.
 *
 * <p>{@link #today()} is the day {@link #now()} falls on in Israel, as the system's clock answers
 * it, and {@code now()} is cut to the microsecond, as the port promises (ADR-088).
 */
@Primary
public final class SettableClock implements Clock {

    /**
     * Where the clock stands at the start of every test: 10:00 on 22 December 2026 in Israel. Every
     * date {@code DaysAhead} gives is counted from its day.
     */
    public static final Instant START = Instant.parse("2026-12-22T08:00:00Z");

    private final AtomicReference<Instant> now = new AtomicReference<>(START);

    /**
     * The day {@link #START} falls on in Israel.
     *
     * @return the start's day
     */
    public static LocalDate startDay() {
        return LocalDate.ofInstant(START, IsraelDateTime.ZONE);
    }

    /**
     * Moves the clock forward.
     *
     * @param step how far, not negative
     * @throws IllegalArgumentException when the step is negative: a test moves time forward only
     */
    public void advanceBy(Duration step) {
        Objects.requireNonNull(step, "step");
        if (step.isNegative()) {
            throw new IllegalArgumentException("the clock moves forward only: " + step);
        }
        now.updateAndGet(current -> current.plus(step).truncatedTo(ChronoUnit.MICROS));
    }

    /** Puts the clock back at {@link #START}. */
    public void reset() {
        now.set(START);
    }

    @Override
    public Instant now() {
        return now.get();
    }

    @Override
    public LocalDate today() {
        return LocalDate.ofInstant(now.get(), IsraelDateTime.ZONE);
    }
}
