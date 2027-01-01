/**
 * Planning's live-updates adapter (ADR-130): implements {@code LiveUpdates}. Once the event stream
 * is built (#193), it sends through the registry of open streams in {@code shared.adapter.out.sse},
 * and the stream's endpoint is in {@code web.stream} (ADR-140). Until then a stand-in sends
 * nothing.
 */
@NullMarked
package com.dispatchflow.planning.adapter.out.sse;

import org.jspecify.annotations.NullMarked;
