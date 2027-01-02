package com.dispatchflow;

import com.dispatchflow.shared.application.SettableClock;
import java.time.LocalDate;

/**
 * The delivery dates an integration test places its orders on when it goes through the API or the
 * use case. An {@code @IntegrationTest} runs on the {@link SettableClock}, and the core refuses an
 * order dated more than a year after that clock's day (BR-141), so such a test counts its dates
 * from that day. The {@code TomcatIntegrationTest} kind keeps the real clock, against which these
 * dates, counted from a fixed day, fall into the past as time goes by: it takes none of them. A
 * test that calls the aggregate passes a today of its own.
 *
 * <p>The database is shared, so each class takes days no other class takes:
 *
 * <ul>
 *   <li>{@code OrderControllerIT}: 10 to 99, and the day a year ahead
 *   <li>{@code PlaceOrderIT}: 100
 *   <li>{@code RunSolveJobIT}: 110 to 113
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

    /**
     * The nearest day ahead a test may take. Days 0 and 1 are left out because a test that advances
     * the clock could push them into the past, and the days after {@link #LAST} as a margin under
     * the year's limit (BR-141).
     */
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
