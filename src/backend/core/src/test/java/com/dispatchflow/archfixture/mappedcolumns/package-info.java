/**
 * The entities {@code MappedColumnsTest} builds a metamodel of, one for each kind of column an
 * entity or a collection can map with no attribute (ADR-183), and a plain one that maps none. No
 * aggregate maps any of them, and the persistence unit scans nothing under {@code archfixture}.
 */
@NullMarked
package com.dispatchflow.archfixture.mappedcolumns;

import org.jspecify.annotations.NullMarked;
