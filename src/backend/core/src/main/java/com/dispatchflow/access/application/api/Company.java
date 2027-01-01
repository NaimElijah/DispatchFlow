package com.dispatchflow.access.application.api;

/**
 * The company's profile, which Access owns (FR-125, FR-184, ADR-104): Customers &amp; Orders reads
 * a new customer's defaults from it, and Messaging the name and language its messages use (FR-349,
 * FR-382). The migration creates the one profile row, so there is always one to read (#182); the
 * Admin's settings screen only changes it (FR-125).
 */
public interface Company {

    /**
     * The company's profile now.
     *
     * @return the name, the language, the default window and the default service time
     */
    CompanyFacts getProfile();
}
