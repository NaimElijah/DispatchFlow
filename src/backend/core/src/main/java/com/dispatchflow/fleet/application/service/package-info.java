/**
 * Fleet's use cases (DL §4.2): changing the register, the driver records and the day rosters, the
 * listeners on {@code DriverRetired} and Access's {@code AccountAnonymized}, the driver retention
 * job, the queries, and the implementations of the {@code FleetFacts} and {@code
 * MoveVehicleWithRoute} APIs. The use cases of each aggregate sit in a package of their own, {@code
 * driver}, {@code register} and {@code roster} (ADR-125). This package holds the two that belong to
 * no one aggregate: the implementation of {@code FleetFacts} and the register and drivers screens'
 * queries.
 *
 * <p>A changing use case that needs Access's answer ({@code Accounts}) or Planning's ({@code
 * RecordUsage}) reads it before it changes its one aggregate.
 */
@NullMarked
package com.dispatchflow.fleet.application.service;

import org.jspecify.annotations.NullMarked;
