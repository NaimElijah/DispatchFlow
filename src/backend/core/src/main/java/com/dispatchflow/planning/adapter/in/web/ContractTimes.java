package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.planning.domain.SolveTime;
import com.dispatchflow.shared.DaySeconds;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * Gives Planning's times the type the contract's models hold: a moment is its {@code Instant}, and a
 * time of a plan's day its {@code PlanTime}, worked out from the date's midnight in Israel through the
 * value's own {@code toInstant()} (ADR-155 decision 1). The served JSON writes both.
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
