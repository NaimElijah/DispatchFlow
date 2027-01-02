/**
 * The {@link com.dispatchflow.liveops.domain.alert.Alert} aggregate (DL §4.5, §17): something a
 * dispatcher must look at. Beside it are its states, what an alert is about, the dedupe key that
 * lets each alert be raised only once (ADR-107), and the deadline past which a route that has not
 * started alerts (FR-101).
 */
@NullMarked
package com.dispatchflow.liveops.domain.alert;

import org.jspecify.annotations.NullMarked;
