/**
 * Customers &amp; Orders: who receives what, meaning customers and their locations, orders and
 * order imports. It is one module of the core (DL §2.1). Its root holds only this
 * {@code package-info} and {@code OrdersConfiguration}, which makes beans of the module's built use
 * cases, and of an unbuilt class that a built use case needs (ADR-214); all its other code sits in
 * the packages below ({@code ApplicationRules} rule 15, ADR-140 decision 10).
 */
@NullMarked
@ApplicationModule(allowedDependencies = {"shared", "shared :: *", "access :: api", "access :: events", "audit :: api"})
package com.dispatchflow.orders;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
