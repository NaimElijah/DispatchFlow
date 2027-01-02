/**
 * The web code every module's controllers share (ADR-043, ADR-140):
 *
 * <ul>
 *   <li>{@link
 *       com.dispatchflow.shared.adapter.in.web.Problems}, the one factory of
 *       every error body. It holds the MDC key {@code traceId}, which it reads the request's trace
 *       ID from, and the cap on a 400's items.
 *   <li>{@link com.dispatchflow.shared.adapter.in.web.TraceIds}, which makes a fresh trace ID.
 *   <li>{@link
 *       com.dispatchflow.shared.adapter.in.web.ValueFreeException}, which
 *       puts an exception on a log line with its types and stack frames and no message (ADR-170,
 *       ADR-187).
 *   <li>{@link
 *       com.dispatchflow.shared.adapter.in.web.HandlerOrder}, the order of
 *       every exception handler.
 *   <li>{@link
 *       com.dispatchflow.shared.adapter.in.web.FilterOrder}, the order of the
 *       core's own filters.
 *   <li>{@link com.dispatchflow.shared.adapter.in.web.ClientApi}, where the client API is served.
 *   <li>{@link
 *       com.dispatchflow.shared.adapter.in.web.ReadsOnly}, the mark of a {@code
 *       POST} that changes nothing (ADR-223).
 * </ul>
 *
 * <p>Below it sits the code generated from {@code client-api} at every build and never committed:
 * each module's {@code <Tag>Api} interface in {@code .api} and the {@code …Dto} models in {@code
 * .model} (ADR-140 decision 2, ADR-160). Once the capability check is built (#171), this package
 * also holds {@code @RequiresCapability}, which the generated interfaces then carry (ADR-068).
 *
 * <p>It sits beside the kernel, below {@code web}, so every module's {@code in/web} controller and
 * handler, and every job that logs a failure, use it without depending on {@code web}. Only
 * adapters and {@code web} use its types, which never reach a use case.
 */
@NullMarked
@NamedInterface("adapter.in.web")
package com.dispatchflow.shared.adapter.in.web;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
