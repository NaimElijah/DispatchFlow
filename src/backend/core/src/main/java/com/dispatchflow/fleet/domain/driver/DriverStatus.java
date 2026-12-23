package com.dispatchflow.fleet.domain.driver;

import com.dispatchflow.fleet.domain.driver.Driver.StatusKind;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Where a driver is in their lifecycle (DL §9.7): active, retired, then anonymized, either a year
 * after retirement (BR-98, NFR-184) or with their account (NFR-258, ADR-103). The record stays in
 * every state, because plans refer to it (BR-43).
 */
public sealed interface DriverStatus {

    /** The driver may be rostered and changed. */
    record Active() implements DriverStatus {}

    /**
     * The driver was retired: offered for no new plan (FR-193), and kept on past ones.
     *
     * @param retiredAt when they were retired
     */
    record Retired(Instant retiredAt) implements DriverStatus {

        /** Checks the time is present. */
        public Retired {
            Objects.requireNonNull(retiredAt, "retiredAt");
        }
    }

    /**
     * The driver's name and phone were removed at the end of retention (BR-98, NFR-258, ADR-075).
     *
     * @param retiredAt when they were retired, or empty for a driver anonymized with their account
     *     while still active
     * @param anonymizedAt when their personal fields were removed
     */
    record Anonymized(Optional<Instant> retiredAt, Instant anonymizedAt) implements DriverStatus {

        /** Checks both are present. */
        public Anonymized {
            Objects.requireNonNull(retiredAt, "retiredAt");
            Objects.requireNonNull(anonymizedAt, "anonymizedAt");
        }
    }

    /**
     * Rebuilds a status from the driver's stored columns. The driver's own getter calls it, and so
     * does the module's read side, which loads no driver (ADR-178 decision 3). Nothing else may.
     *
     * @param kind the stored status's name
     * @param retiredAt when the driver was retired, if they were
     * @param anonymizedAt when their personal fields were removed, if they were
     * @return the status, with the times it keeps
     * @throws StoredStateInvalid when no status has the name, the times are not the ones that status
     *     keeps, or the driver was anonymized before being retired
     */
    static DriverStatus ofStored(String kind, @Nullable Instant retiredAt, @Nullable Instant anonymizedAt) {
        StatusKind statusKind = Arrays.stream(StatusKind.values())
                .filter(known -> known.name().equals(kind))
                .findFirst()
                .orElseThrow(() -> new StoredStateInvalid(Driver.class, "the stored status has no known name"));
        return switch (statusKind) {
            case ACTIVE -> {
                if (retiredAt != null || anonymizedAt != null) {
                    throw timesDoNotFit();
                }
                yield new Active();
            }
            case RETIRED -> {
                if (retiredAt == null || anonymizedAt != null) {
                    throw timesDoNotFit();
                }
                yield new Retired(retiredAt);
            }
            case ANONYMIZED -> {
                if (anonymizedAt == null) {
                    throw timesDoNotFit();
                }
                if (retiredAt != null && anonymizedAt.isBefore(retiredAt)) {
                    throw new StoredStateInvalid(Driver.class, Driver.ANONYMIZED_AFTER_RETIRED);
                }
                yield new Anonymized(Optional.ofNullable(retiredAt), anonymizedAt);
            }
        };
    }

    private static StoredStateInvalid timesDoNotFit() {
        return new StoredStateInvalid(Driver.class, "a driver's status keeps exactly its own times");
    }
}
