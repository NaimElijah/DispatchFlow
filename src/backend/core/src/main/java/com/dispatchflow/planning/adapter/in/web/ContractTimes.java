package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.shared.DaySeconds;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Converts Planning's times to the type the contract's models hold, an {@code OffsetDateTime} in
 * UTC (ADR-155 decision 1). The contract calls a moment an {@code Instant}, and a time of a plan's
 * day a {@code PlanTime}. The second is worked out from the date's midnight in Israel, by the
 * value's own {@code toInstant()}.
 */
final class ContractTimes {

    private ContractTimes() {}

    static OffsetDateTime of(Instant moment) {
        return moment.atOffset(ZoneOffset.UTC);
    }

    static OffsetDateTime of(SolveTime time) {
        return of(time.toInstant());
    }

    static OffsetDateTime of(DaySeconds time) {
        return of(time.toInstant());
    }
}
