package com.dispatchflow.archfixture.theta.application.service;

/**
 * Clean: a record in a services package, which no rule counts as a service.
 *
 * @param count how many ledgers there are
 */
public record LedgerCount(long count) {}
