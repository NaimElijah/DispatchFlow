/**
 * Orders, one module of the core (DL §2.1). Its root holds only this {@code package-info} and
 * {@code OrdersConfiguration}, which makes the module's built use cases beans; all its code sits in
 * the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(allowedDependencies = {"shared", "shared :: *", "access :: api", "access :: events", "audit :: api"})
package com.dispatchflow.orders;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
