package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Clean for rule 8: a listener that reacts on its own thread, so a service it called would open a
 * fresh transaction. It names no ID, which rule 11 would flag.
 */
public class ListensAsync {

    /** Reacts after the commit, on another thread. */
    @Async
    @TransactionalEventListener
    public void on(Object event) {}
}
