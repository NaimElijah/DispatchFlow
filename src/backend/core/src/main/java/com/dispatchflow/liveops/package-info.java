/**
 * Live Operations, one module of the core (DL §2.1). Its root holds only this {@code package-info}
 * and {@code LiveOpsConfiguration}, which makes beans of the use cases that are built or that a
 * built use case needs (ADR-214); all its other code sits in the packages below ({@code
 * ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(
        allowedDependencies = {
            "shared",
            "shared :: *",
            "planning :: api",
            "planning :: spi",
            "planning :: events",
            "orders :: api",
            "orders :: spi",
            "orders :: events",
            "fleet :: api",
            "fleet :: events",
            "access :: api",
            "access :: events",
            "audit :: api"
        })
package com.dispatchflow.liveops;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
