/**
 * Customers &amp; Orders' use cases (DL §4.3, §6.2, §13; TS §6.2): one class per command and per
 * job (with a second, {@code ...Change}, where ADR-129 decision 3 splits it), the implementations
 * of its published API, and the query classes of its screens. The use cases of each aggregate sit
 * in their own package, {@code customer}, {@code order} and {@code importbatch} (ADR-125). This
 * package holds the two that use no aggregate: the job that forgets unused geocodes, and {@code
 * ServiceAreaCheckService}, which implements the published service-area check.
 *
 * <p>A command makes its outside calls first. Then, in one transaction, it changes at most one
 * existing aggregate, beside any new ones it creates, and writes its audit record (DL §6.1, §6.3;
 * NFR-23).
 */
@NullMarked
package com.dispatchflow.orders.application.service;

import org.jspecify.annotations.NullMarked;
