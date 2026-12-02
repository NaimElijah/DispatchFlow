/**
 * The kernel's timed triggers (ADR-130, ADR-166): {@code EventPublicationRetries}, which resubmits
 * the event publications whose listener failed and purges the completed ones, ADR-064's retries
 * and retention for Spring Modulith's registry. They run behind {@code SchedulingConfiguration}'s
 * gate, as every module's jobs do.
 */
@NullMarked
package com.dispatchflow.shared.adapter.in.schedule;

import org.jspecify.annotations.NullMarked;
