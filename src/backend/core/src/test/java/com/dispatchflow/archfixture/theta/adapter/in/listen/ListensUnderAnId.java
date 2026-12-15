package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/** Rule 11, clean: a listener that names the ID the registry stores with its publications. */
public class ListensUnderAnId {

    /** Reacts after the commit, on another thread, under a stable ID. */
    @Async
    @TransactionalEventListener(id = "theta.listens-under-an-id")
    public void on(Object event) {}
}
