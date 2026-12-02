package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.modulith.events.ApplicationModuleListener;

/** Rule 11, clean: a Spring Modulith module listener that names its ID. */
public class ModuleListenerUnderAnId {

    /** Reacts after the commit under a stable ID. */
    @ApplicationModuleListener(id = "theta.module-listener-under-an-id")
    public void on(Object event) {}
}
