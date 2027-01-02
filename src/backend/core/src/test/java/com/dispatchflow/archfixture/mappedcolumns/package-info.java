/**
 * The entities {@code MappedColumnsTest} builds a metamodel of. Most map a column that no attribute
 * holds (ADR-183), and between them they cover each such kind but an embeddable's discriminator. A
 * plain one maps none, and one has a two-column key that is an {@code @IdClass} (ADR-204). No
 * aggregate maps such a column, and the tests' persistence unit scans nothing under {@code
 * archfixture}.
 */
@NullMarked
package com.dispatchflow.archfixture.mappedcolumns;

import org.jspecify.annotations.NullMarked;
