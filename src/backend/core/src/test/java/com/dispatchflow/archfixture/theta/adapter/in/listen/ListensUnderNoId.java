package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/** Rule 11: a listener whose ID is its method's signature, so a rename strands its publications. */
public class ListensUnderNoId {

    /** Reacts after the commit, on another thread, under no ID of its own. */
    @Async
    @TransactionalEventListener
    public void on(Object event) {}
}
