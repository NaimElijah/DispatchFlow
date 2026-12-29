/**
 * Planning's stored travel matrices (BR-37, ADR-052, ADR-231): {@code JpaStoredMatrices} keeps each
 * plan's matrix in {@code planning.plan_matrix}, an adapter table mapped by an entity with the plan's
 * ID as its key and no version (ADR-204). It reads the row through Spring Data and writes it in one
 * native upsert. Its Spring Data interface stays package-private here.
 */
@NullMarked
package com.dispatchflow.planning.adapter.out.persistence.matrix;

import org.jspecify.annotations.NullMarked;
