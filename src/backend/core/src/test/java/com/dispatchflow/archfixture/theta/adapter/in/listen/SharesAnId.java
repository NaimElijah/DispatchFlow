package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/** Rule 11: one of two listeners under one ID, so each could complete the other's publications. */
public class SharesAnId {

    /** Reacts after the commit under an ID another listener names too. */
    @Async
    @TransactionalEventListener(id = "theta.shared-id")
    public void on(Object event) {}
}
