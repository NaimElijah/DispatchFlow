package com.dispatchflow.archfixture.zeta.gate.application.api;

/**
 * Rule 8: stands in for an Access {@code api} type that the reader may not use: any but the
 * {@code Actor}, its roles and {@code CurrentActor}.
 */
public record GateAccount(String name) {}
