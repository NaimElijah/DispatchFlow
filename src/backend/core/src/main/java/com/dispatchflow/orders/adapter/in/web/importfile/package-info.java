/**
 * The order import file reader (ADR-086, FR-10): it turns an upload's bytes into numbered rows of
 * named fields, or refuses a file it cannot read with its reason, and {@code ImportRowParser} then
 * turns each {@code RawRow} into an {@code ImportRow}, parsing every cell into a domain value or
 * keeping its refusal. The reader and parser are Customers & Orders' web adapter, so Customers &
 * Orders receives rows and never reads bytes ({@code PreviewOrderImport} and {@code ImportRow}). It
 * reads the Alpha's strict UTF-8 CSV only (TS §6, <em>Imports</em>); Windows-1255 and Excel arrive
 * in M7.
 */
@NullMarked
package com.dispatchflow.orders.adapter.in.web.importfile;

import org.jspecify.annotations.NullMarked;
