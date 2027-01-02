package com.dispatchflow.access.application.api;

/**
 * The company's profile, which Access owns (FR-125, FR-184, ADR-104): Customers &amp; Orders reads
 * a new customer's defaults from it. Once messages are built, Messaging reads from it the name and
 * language they use (FR-349, FR-382). The migration creates the one profile row, so there is always
 * one to read; the Admin's settings screen, once built, only changes it (FR-125).
 */
public interface Company {

    /**
     * The company's profile now.
     *
     * @return the name, the language, the default window and the default service time
     */
    CompanyFacts getProfile();
}
