package com.dispatchflow.shared.application;

import com.dispatchflow.shared.Version;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Refuses a change that another change got ahead of, most often one made against a version of a
 * record that is no longer current (BR-76, ADR-057). It is not a domain refusal, so it is no {@code
 * DomainError}. The message names the kind and the ID only, never personal data (NFR-19).
 *
 * <p>{@link #requireCurrent} throws it in a use case, against the version the caller read. The
 * persistence adapters throw it when a save or an insert loses to another transaction: the version
 * moved, a row lock wasn't got, or the other transaction stored the same key first (ADR-126).
 * Building a solve's request throws it too, when the data changed between two of its reads.
 *
 * <p>{@code web} answers a call as follows (ADR-121 decision 4, ADR-140 decisions 5 to 7):
 *
 * <ul>
 *   <li>A call that sent {@code If-Match}, with the version a read's {@code ETag} gave it, or
 *       {@code If-None-Match: *}, when it expects nothing to be stored yet, gets 412 and {@link
 *       #code()}.
 *   <li>A version sent in the request body, such as to accept a proposal, that {@code
 *       requireCurrent} refuses gets 409 and the same code.
 *   <li>Any other case is re-run at once by {@code web}'s call wrapper, up to three more times, and
 *       then gets 503 {@code TRY_AGAIN_LATER} with {@code Retry-After}. So a save's conflict on a
 *       call that sent a body version is re-run, and the next try's {@code requireCurrent} answers
 *       409.
 * </ul>
 *
 * <p>Once a read-write transaction of a try has committed, no race of that try is re-run or
 * answered as one: the call gets 500 (ADR-142). A listener adapter retries at once too (DL §11). A
 * retry re-runs the whole use case in a new transaction.
 *
 * <p>{@link #comparedTheRequestsVersion()} says whether {@code requireCurrent} threw it.
 * {@code web} can't see a version sent in a body, so only this flag lets it answer 409 instead of
 * retrying.
 */
public final class StaleVersion extends RuntimeException {

    private final String kind;
    private final UUID id;
    private final boolean comparedTheRequestsVersion;

    /** The stable code {@code web}'s handler answers with, beside the 412 or 409 status. */
    public static final String CODE = "STALE_VERSION";

    /**
     * Creates the error for a conflict found by anything but {@code requireCurrent}, such as a save
     * that another transaction beat, so it compared no version the request sent.
     *
     * @param kind what was changed, such as {@code Plan}
     * @param id the changed record's ID
     */
    public StaleVersion(String kind, UUID id) {
        this(kind, id, false);
    }

    /**
     * Creates the same error, and keeps the failure that showed the conflict: a version that moved,
     * a lock not got or a row stored twice.
     *
     * @param kind what was changed, such as {@code Plan}
     * @param id the changed record's ID
     * @param cause the persistence layer's failure, whose message must quote no stored value
     *     (NFR-19)
     */
    public StaleVersion(String kind, UUID id, Throwable cause) {
        super(message(kind, id), Objects.requireNonNull(cause, "cause"));
        this.kind = kind;
        this.id = id;
        this.comparedTheRequestsVersion = false;
    }

    private StaleVersion(String kind, UUID id, boolean comparedTheRequestsVersion) {
        super(message(kind, id));
        this.kind = kind;
        this.id = id;
        this.comparedTheRequestsVersion = comparedTheRequestsVersion;
    }

    private static String message(String kind, UUID id) {
        return Objects.requireNonNull(kind, "kind") + " " + Objects.requireNonNull(id, "id")
                + " changed since it was read";
    }

    /**
     * Refuses a change made against a version that is no longer current. A use case calls it
     * straight after loading, with the version the caller last read: from {@code If-Match}, or,
     * once accepting a proposal is built, from the request body (ADR-121). JPA's {@code @Version}
     * only guards the time between this transaction's load and its commit, so this check covers the
     * time before.
     *
     * @param kind what is being changed, such as {@code Plan}
     * @param id the changed record's ID
     * @param loaded the version the use case just loaded
     * @param expected the version the caller last read
     * @throws StaleVersion when the two differ, marked as comparing the request's version
     */
    public static void requireCurrent(String kind, UUID id, Version loaded, Version expected) {
        Objects.requireNonNull(loaded, "loaded");
        Objects.requireNonNull(expected, "expected");
        if (!loaded.equals(expected)) {
            throw new StaleVersion(kind, id, true);
        }
    }

    /**
     * The same check, for an aggregate that may not be stored yet: a singleton or a date's roster
     * whose first change the caller makes with {@code If-None-Match: *} (ADR-126).
     *
     * @param kind what is being changed, such as {@code MessagingSettings}
     * @param id the changed record's ID
     * @param loaded the version the use case just loaded, or empty when it was never saved
     * @param expected the version the caller last read, or empty when it read none and sent {@code
     *     If-None-Match: *}
     * @throws StaleVersion when the two differ: one is empty and the other isn't, or both are there
     *     and unequal; marked as comparing the request's version
     */
    public static void requireCurrent(String kind, UUID id, Optional<Version> loaded, Optional<Version> expected) {
        Objects.requireNonNull(loaded, "loaded");
        Objects.requireNonNull(expected, "expected");
        if (!loaded.equals(expected)) {
            throw new StaleVersion(kind, id, true);
        }
    }

    /**
     * The stable code.
     *
     * @return {@value #CODE}
     */
    public String code() {
        return CODE;
    }

    /**
     * What was changed, for the problem's {@code params}.
     *
     * @return the kind, such as {@code Plan}
     */
    public String kind() {
        return kind;
    }

    /**
     * The record's ID, for the problem's {@code params}.
     *
     * @return the ID
     */
    public UUID id() {
        return id;
    }

    /**
     * Whether this compared the version the request sent, so the call wrapper never retries it.
     *
     * @return {@code true} when {@link #requireCurrent} threw it, {@code false} for any other
     *     conflict, such as a save's
     */
    public boolean comparedTheRequestsVersion() {
        return comparedTheRequestsVersion;
    }
}
