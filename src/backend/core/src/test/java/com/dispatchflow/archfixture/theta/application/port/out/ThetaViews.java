package com.dispatchflow.archfixture.theta.application.port.out;

/** A module's query port, which its views are read through (ADR-120, ADR-178). */
public interface ThetaViews {

    /**
     * Counts the ledgers a view shows.
     *
     * @return how many there are
     */
    long ledgerCount();
}
