package com.dispatchflow.fleet.domain;

/**
 * Whether a vehicle or a driver may be rostered, or an account may be registered as a driver, as
 * the use case read it before the call (DL §4.2). For a vehicle it is the fleet register's answer.
 * For a driver it is Access's answer that the account is active and holds the Driver role, together
 * with the driver record's own state. {@code Driver.register} and {@code Driver.rosterDefaultOn}
 * take Access's answer alone, because they look at the driver's record themselves.
 */
public enum ActiveState {
    /** An active vehicle, or an active driver whose account is active and holds the Driver role. */
    ACTIVE,
    /** Anything else: retired, deactivated, never registered, or without the Driver role. */
    NOT_ACTIVE
}
