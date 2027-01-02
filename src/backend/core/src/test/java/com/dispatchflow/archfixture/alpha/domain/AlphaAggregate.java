package com.dispatchflow.archfixture.alpha.domain;

import com.dispatchflow.shared.AggregateRoot;

/** An aggregate whose only constructor is private, built by its own factory. */
public final class AlphaAggregate extends AggregateRoot {

    private AlphaAggregate() {}

    /**
     * Creates the aggregate, as a root's creation factory does.
     *
     * @return a new aggregate
     */
    public static AlphaAggregate open() {
        return new AlphaAggregate();
    }
}
