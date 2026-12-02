package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Rule 11: a listener declared on an abstract class, which every bean that extends it registers
 * again under its one ID.
 */
public abstract class InheritedListenerUnderAnId {

    /** Reacts after the commit, on another thread, under an ID each subclass would share. */
    @Async
    @TransactionalEventListener(id = "theta.inherited-listener")
    public void on(Object event) {}
}
