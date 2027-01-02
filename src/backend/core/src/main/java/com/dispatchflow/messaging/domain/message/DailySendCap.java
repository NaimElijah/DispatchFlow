package com.dispatchflow.messaging.domain.message;

import com.dispatchflow.shared.StoredStateInvalid;
import java.util.List;

/**
 * How much of today's cap of 1,000 messages is used (NFR-196). A claimed message counts even before
 * the provider answers, because it may have left; one that the provider refused doesn't ({@link
 * MessageState#countsTowardTheDailyCap}). The answers to replies count too (ADR-121): the
 * repository adds the ones counted today.
 *
 * <p>Once messages are built, the sender reads it before each claim. While the cap is reached,
 * sending waits for midnight, a message still waiting 15 minutes after its trigger is dropped
 * (NFR-190), and a reply's answer is skipped for good. The day is Israel's (ADR-088).
 *
 * @param claimedToday how many messages and reply answers count toward today's cap
 */
public record DailySendCap(int claimedToday) {

    /**
     * The most messages a day (NFR-196). The sender's messages count once claimed, not only once
     * accepted, because a claimed message may have left (ADR-108).
     */
    public static final int LIMIT = 1_000;

    /**
     * Checks the count.
     *
     * @throws StoredStateInvalid when the count is negative, which no stored messages give
     */
    public DailySendCap {
        if (claimedToday < 0) {
            throw new StoredStateInvalid(DailySendCap.class, "a count of claimed messages is never negative");
        }
    }

    /**
     * Counts the messages whose state counts toward the cap ({@link
     * MessageState#countsTowardTheDailyCap}). The reply answers are not among them.
     *
     * @param claimedToday the states of the messages whose state changed today
     * @return the cap, with only these messages counted
     */
    public static DailySendCap counting(List<MessageState> claimedToday) {
        return new DailySendCap((int) List.copyOf(claimedToday).stream()
                .filter(MessageState::countsTowardTheDailyCap)
                .count());
    }

    /**
     * Whether another message may be sent today.
     *
     * @return {@code true} while fewer than 1,000 count
     */
    public boolean hasRoom() {
        return claimedToday < LIMIT;
    }
}
