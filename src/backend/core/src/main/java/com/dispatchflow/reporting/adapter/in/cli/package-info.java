/**
 * Reporting's server steps (ADR-130, ADR-131), which a person runs at a prompt or from a runbook
 * once they are built: its part of the steps that span every module, the personal-data requests
 * (NFR-49, NFR-185), the company's export and its deletion (NFR-150) and the pilot-day export
 * (FR-289). Each module's step runs in one audited transaction of its own, a rerun completes a run
 * that stopped, and one runbook script runs every module's step in order (ADR-131). Reporting holds
 * no personal data (ADR-109), so its step has no personal columns to work on. Their use cases are
 * left out until the steps are designed (ADR-120 decision 9).
 */
@NullMarked
package com.dispatchflow.reporting.adapter.in.cli;

import org.jspecify.annotations.NullMarked;
