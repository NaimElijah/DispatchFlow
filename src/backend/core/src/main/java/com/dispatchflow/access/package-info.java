/**
 * Access, one module of the core (DL §2.1). Its root holds only this {@code package-info} and
 * {@code AccessConfiguration}, which makes the module's built use cases beans; all its other code
 * sits in the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(allowedDependencies = {"shared", "shared :: *", "audit :: api"})
package com.dispatchflow.access;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
