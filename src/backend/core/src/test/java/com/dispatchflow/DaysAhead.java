package com.dispatchflow;

import com.dispatchflow.shared.application.SettableClock;
import java.time.LocalDate;

/**
 * The delivery dates an integration test places its orders on when it goes through the API or the
 * use case. An {@code @IntegrationTest} runs on the {@link SettableClock}, which refuses a date
 * more than a year after its day (BR-141), so such a test counts its dates from that day. The
 * {@code TomcatIntegrationTest} kind keeps the real clock, so these dates slip into its past from
 * 2027: it takes none of them. One that calls the aggregate passes a today of its own.
 *
 * <p>The database is shared, so each class takes days no other class takes:
 *
 * <ul>
 *   <li>{@code OrderControllerIT}: 10 to 99, and the day a year ahead
 *   <li>{@code PlaceOrderIT}: 100
 *   <li>{@code RunSolveJobIT}: 110 to 112
 *   <li>{@code RunSolveJobDefectIT}: 120
 *   <li>{@code OrderImportControllerIT}: 130 to 169
 *   <li>{@code ConfirmOrderImportIT}: 170 and 171
 *   <li>{@code ImportedCustomersIT}: 180 to 184
 *   <li>{@code ExpireImportPreviewsScheduleIT}: 190
 * </ul>
 *
 * <p>The roster of the clock's own day, {@link #today()}, is {@code FleetRosterControllerIT}'s alone.
 */
public final class DaysAhead {

    /** The day the shared clock starts every test on, in Israel. */
    private static final LocalDate TODAY = SettableClock.startDay();

    /** Leaves out the days at either end, which a test that advances the clock could refuse. */
    private static final int FIRST = 2;

    private static final int LAST = 360;

    private DaysAhead() {}

    /**
     * The day the shared clock starts every test on, in Israel, from which {@link #of} counts.
     *
     * @return the clock's start day
     */
    public static LocalDate today() {
        return TODAY;
    }

    /**
     * The day a number of days after the clock's day, in Israel (ADR-088).
     *
     * @param days how many days ahead, from the calling class's own
     * @return the day, which an order may have whenever the run reaches it
     * @throws IllegalArgumentException for a day too near today or the year's end to be sure of
     */
    public static LocalDate of(int days) {
        if (days < FIRST || days > LAST) {
            throw new IllegalArgumentException("a test's order lies " + FIRST + " to " + LAST + " days ahead");
        }
        return TODAY.plusDays(days);
    }
}
