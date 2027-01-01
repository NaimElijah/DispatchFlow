/**
 * Orders' auto-applied JPA converters (ADR-125, ADR-127 decision 7): each stores a single-column
 * domain value as its stored form and rebuilds it through the rule that first made it. {@code
 * RowErrorsConverter} stores an import row's errors as JSON, and {@code CellTextsConverter} an
 * unreadable row's cell texts (ADR-228). They sit in their own package so the persistence package
 * stays under ADR-125's file budget; Hibernate finds them by scan, so no production class names
 * them.
 */
@NullMarked
package com.dispatchflow.orders.adapter.out.persistence.converter;

import org.jspecify.annotations.NullMarked;
