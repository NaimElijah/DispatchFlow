/**
 * Customers &amp; Orders' worker (ADR-130): {@code GeocodeCustomersSchedule}, which runs {@code
 * GeocodeCustomers} on the geocoding outbox every few seconds.
 */
@NullMarked
package com.dispatchflow.orders.adapter.in.job;

import org.jspecify.annotations.NullMarked;
