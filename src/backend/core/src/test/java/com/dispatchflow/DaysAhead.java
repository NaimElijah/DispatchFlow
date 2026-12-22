package com.dispatchflow;

import com.dispatchflow.shared.IsraelDateTime;
import java.time.LocalDate;

/**
 * The delivery dates an integration test places its orders on when it goes through the API or the
 * use case. Those run on the real clock, which refuses a date more than a year ahead (BR-141), so
 * such a test counts its dates from today. One that calls the aggregate passes a today of its own,
 * and needs none of these.
 *
 * <p>The database is shared, so each class takes days no other class takes:
 *
 * <ul>
 *   <li>{@code OrderControllerIT}: 10 to 99, and the day a year ahead
 *   <li>{@code PlaceOrderIT}: 100
 *   <li>{@code RunSolveJobIT}: 110 and 111
 *   <li>{@code RunSolveJobDefectIT}: 120
 * </ul>
 */
public final class DaysAhead {

    /** Today in Israel, read once, so every class counts from the same day in a run past midnight. */
    private static final LocalDate TODAY = LocalDate.now(IsraelDateTime.ZONE);

    /** Leaves out the days at either end, which midnight during a run could turn into refused ones. */
    private static final int FIRST = 2;

    private static final int LAST = 360;

    private DaysAhead() {}

    /**
     * The day a number of days after today, in Israel (ADR-088).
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
