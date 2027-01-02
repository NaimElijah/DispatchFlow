/**
 * Fleet, the core's module for the company's depots, vehicles and drivers, and for who drives what
 * on a date (DL §2.1). Its root holds only this {@code package-info} and {@code
 * FleetConfiguration}, which makes the module's built use cases beans; all its other code sits in
 * the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(allowedDependencies = {"shared", "shared :: *", "access :: api", "access :: events", "audit :: api"})
package com.dispatchflow.fleet;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
