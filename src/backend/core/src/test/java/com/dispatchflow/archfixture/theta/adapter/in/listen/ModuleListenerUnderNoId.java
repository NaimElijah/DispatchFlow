package com.dispatchflow.archfixture.theta.adapter.in.listen;

import org.springframework.modulith.events.ApplicationModuleListener;

/** Rule 11: a Spring Modulith module listener under its method's signature alone. */
public class ModuleListenerUnderNoId {

    /** Reacts after the commit under no ID of its own. */
    @ApplicationModuleListener
    public void on(Object event) {}
}
