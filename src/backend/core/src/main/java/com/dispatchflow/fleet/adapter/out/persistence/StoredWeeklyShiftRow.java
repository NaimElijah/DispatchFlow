package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.domain.ShiftHours;
import java.time.DayOfWeek;
import java.util.UUID;

/**
 * One weekday of one driver's weekly shifts, for the drivers read (FR-79, ADR-178).
 *
 * @param driver the account's UUID
 * @param day the weekday
 * @param hours its shift's hours
 */
record StoredWeeklyShiftRow(UUID driver, DayOfWeek day, ShiftHours hours) {}
