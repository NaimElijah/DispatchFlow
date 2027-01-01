/**
 * Fleet's event listeners (ADR-130), once the nightly retention run and retiring a driver are
 * built: {@code AnonymizeDriverWithAccount}, on {@code AccountAnonymized}, and {@code
 * RemoveRoleOfRetiredDriver}, on {@code DriverRetired}.
 */
@NullMarked
package com.dispatchflow.fleet.adapter.in.listen;

import org.jspecify.annotations.NullMarked;
