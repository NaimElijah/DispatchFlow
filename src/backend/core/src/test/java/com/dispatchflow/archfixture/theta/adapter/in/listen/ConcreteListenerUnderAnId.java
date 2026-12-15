package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Rule 11: a listener on a concrete class that {@link ExtendsTheConcreteListener} extends, so the
 * two beans would register it twice under its one ID.
 */
public class ConcreteListenerUnderAnId {

    /** Reacts after the commit, on another thread, under an ID its subclass would share. */
    @Async
    @TransactionalEventListener(id = "theta.concrete-listener")
    public void on(Object event) {}
}
