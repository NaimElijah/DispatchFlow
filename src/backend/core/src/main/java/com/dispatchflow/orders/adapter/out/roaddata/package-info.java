/**
 * Customers & Orders' road-data adapter (ADR-130): implements {@code ServiceAreas} (FR-320). In the
 * Alpha it reads a committed GeoJSON boundary once, at startup; later the area will come from what
 * the monthly road-data build produces.
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.roaddata;

import org.jspecify.annotations.NullMarked;
