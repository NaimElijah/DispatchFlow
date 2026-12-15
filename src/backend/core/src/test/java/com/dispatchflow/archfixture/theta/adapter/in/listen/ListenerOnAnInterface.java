package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/** Rule 11: a listener declared on an interface, which each bean that implements it inherits. */
public interface ListenerOnAnInterface {

    /** Reacts after the commit, on another thread, under an ID each implementation would share. */
    @Async
    @TransactionalEventListener(id = "theta.interface-listener")
    default void on(Object event) {}
}
