/**
 * Customers &amp; Orders' timed triggers (ADR-130): the hourly {@code ExpireImportPreviews} and,
 * once the nightly retention run is built (ADR-121 decision 9), its three steps at 03:00:
 * {@code ForgetUnusedGeocodes}, {@code AnonymizeCustomers} and {@code AnonymizeOrders}.
 */
@NullMarked
package com.dispatchflow.orders.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
