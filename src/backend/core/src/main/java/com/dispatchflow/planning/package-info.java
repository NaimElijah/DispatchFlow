/**
 * Planning, one module of the core (DL §2.1). Its root holds only this {@code package-info} and
 * {@code PlanningConfiguration}, which makes the module's built use cases beans; all its other
 * code sits in the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(
        allowedDependencies = {
            "shared",
            "shared :: *",
            "fleet :: api",
            "fleet :: spi",
            "fleet :: events",
            "orders :: api",
            "orders :: spi",
            "orders :: events",
            "access :: api",
            "access :: events",
            "audit :: api"
        })
package com.dispatchflow.planning;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
