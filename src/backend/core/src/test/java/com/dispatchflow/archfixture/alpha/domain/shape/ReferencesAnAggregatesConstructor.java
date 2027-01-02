package com.dispatchflow.archfixture.alpha.domain.shape;

import java.util.function.Supplier;

/** Wrong: a constructor reference builds the aggregate outside its root as a call would. */
public final class ReferencesAnAggregatesConstructor {

    private ReferencesAnAggregatesConstructor() {}

    /**
     * Hands out a reference to the aggregate's constructor, which the rule refuses.
     *
     * @return a supplier that builds a new aggregate
     */
    public static Supplier<AggregateWithHibernatesConstructor> builder() {
        return AggregateWithHibernatesConstructor::new;
    }
}
