/**
 * The order import file reader (ADR-086, FR-10): it turns an upload's bytes into numbered rows of
 * named fields, or refuses a file it cannot read with its reason, and {@code ImportRowParser} then
 * turns each {@code RawRow} into an {@code ImportRow}, parsing every cell into a domain value or
 * keeping its refusal; a row whose cells don't line up with the header is refused whole. The reader
 * and parser are part of the module's web adapter, so its use cases and domain receive rows and
 * never read bytes ({@code PreviewOrderImport} and {@code ImportRow}). The reader reads the Alpha's
 * strict UTF-8 CSV only (TS §6, <em>Imports</em>); Windows-1255 and Excel are read once that is
 * built.
 */
@NullMarked
package com.dispatchflow.orders.adapter.in.web.importfile;

import org.jspecify.annotations.NullMarked;
