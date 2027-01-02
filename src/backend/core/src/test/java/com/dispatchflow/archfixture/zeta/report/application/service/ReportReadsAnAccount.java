package com.dispatchflow.archfixture.zeta.report.application.service;

import com.dispatchflow.archfixture.zeta.gate.application.api.GateAccount;

/**
 * Rule 8: of the {@code api} of the actor's module, a reader may use only the types the rule
 * names, though rules 1 and 2 allow the others.
 */
public record ReportReadsAnAccount(GateAccount account) {}
