package com.dispatchflow.shared.adapter.in.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a controller's method that changes nothing, though its HTTP method says it may: a read sent
 * as a {@code POST}, because what it asks for is personal data and a URL must hold none (ADR-223).
 * Its refusals then leave no audit record, as a {@code GET}'s don't (NFR-23).
 *
 * <p>Never put it on a method whose use case stores anything: a refused try to change something
 * would then go unrecorded.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ReadsOnly {}
