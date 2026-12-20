/**
 * Customers &amp; Orders' tables for geocoding, which hold no aggregate's state: the geocode cache
 * (FR-13, ADR-085, ADR-173 decision 3), and from #208 the outbox. Each is an adapter table, mapped by
 * an entity of its own here, with its natural key and no version (ADR-204), so the data inventory's
 * check sees its personal columns (ADR-181). It sits below {@code persistence} because that package
 * holds 18 files already (ADR-125).
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.persistence.geocoding;

import org.jspecify.annotations.NullMarked;
