/**
 * Fleet's geocoding adapter (ADR-120 P4, ADR-131, ADR-173): once setting a depot's location by
 * address is built (FR-130), it implements the port of Fleet's own that geocodes a depot's address;
 * that port is not declared yet. Fleet and Customers &amp; Orders have no relationship, and no
 * adapter uses another module's (ADR-130 decision 7), so it doesn't share Customers &amp; Orders'.
 * Each provider sits in a subpackage of its own, as in Customers &amp; Orders.
 */
@NullMarked
package com.dispatchflow.fleet.adapter.out.geocoding;

import org.jspecify.annotations.NullMarked;
