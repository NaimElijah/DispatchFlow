/**
 * Messaging, one module of the core (DL §2.1). Its root holds only this {@code package-info} and
 * {@code MessagingConfiguration}, which makes each use case a bean once it is built; all its other
 * code sits in the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(
        allowedDependencies = {
            "shared",
            "shared :: *",
            "liveops :: api",
            "liveops :: events",
            "planning :: api",
            "planning :: events",
            "orders :: api",
            "orders :: events",
            "access :: api",
            "access :: events",
            "audit :: api"
        })
package com.dispatchflow.messaging;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
