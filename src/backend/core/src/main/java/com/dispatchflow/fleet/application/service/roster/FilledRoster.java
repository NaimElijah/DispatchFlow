package com.dispatchflow.fleet.application.service.roster;

import com.dispatchflow.fleet.domain.roster.RosterFill;
import com.dispatchflow.shared.Version;
import java.util.Objects;
import java.util.Optional;

/**
 * What {@link FillDayRoster} answers: the drivers it filled and skipped, and the roster's version
 * after the fill, which the web adapter sends as the {@code ETag} (BR-76).
 *
 * @param fillResult the drivers filled, and the drivers skipped with their reasons (ADR-103)
 * @param version the roster's version once the fill is stored, or empty when the date has no stored
 *     roster, because the fill gave nobody a value and so stored none
 */
public record FilledRoster(RosterFill fillResult, Optional<Version> version) {

    /** Checks both parts are present. */
    public FilledRoster {
        Objects.requireNonNull(fillResult, "fillResult");
        Objects.requireNonNull(version, "version");
    }
}
