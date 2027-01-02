package com.dispatchflow.archfixture.zeta.report.adapter.out;

import com.dispatchflow.archfixture.zeta.lower.domain.LowerValue;

/**
 * Rule 8 binds every class of the reader, its adapters as well as its application: this adapter of
 * {@code report} uses {@code lower}'s domain.
 */
public record ReportAdapterReadsTheDomain(LowerValue value) {}
