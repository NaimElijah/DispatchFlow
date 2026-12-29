/**
 * The entities {@code MappedColumnsTest} builds a metamodel of, one for each kind of column an
 * entity or a collection can map with no attribute (ADR-183), a plain one that maps none, and one
 * whose two-column key is an {@code @IdClass} (ADR-204). No aggregate maps any of them, and the
 * persistence unit scans nothing under {@code archfixture}.
 */
@NullMarked
package com.dispatchflow.archfixture.mappedcolumns;

import org.jspecify.annotations.NullMarked;
