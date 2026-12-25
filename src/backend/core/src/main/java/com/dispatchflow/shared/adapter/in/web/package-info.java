/**
 * The web code every module's controllers share (ADR-043, ADR-140). It holds {@link
 * com.dispatchflow.shared.adapter.in.web.Problems}, the one factory of every error body, with the
 * MDC key {@code traceId} it reads the request's trace ID from and the cap on a 400's items, {@link
 * com.dispatchflow.shared.adapter.in.web.TraceIds}, which makes a fresh trace ID, {@link
 * com.dispatchflow.shared.adapter.in.web.ValueFreeException}, which puts an exception on a log line
 * with its types and stack frames and no message (ADR-170, ADR-187), and {@link
 * com.dispatchflow.shared.adapter.in.web.HandlerOrder}, the order of every exception handler, and
 * {@link com.dispatchflow.shared.adapter.in.web.FilterOrder}, the order of the core's own filters,
 * and {@link com.dispatchflow.shared.adapter.in.web.ClientApi}, where the client API is served, and
 * {@link com.dispatchflow.shared.adapter.in.web.ReadsOnly}, the mark of a {@code POST} that changes
 * nothing (ADR-223).
 * Below it sits the code generated from {@code client-api} at every build and never committed: each
 * module's {@code <Tag>Api} interface in {@code .api} and the {@code …Dto} models in {@code .model}
 * (ADR-140 decision 2, ADR-160). It will hold {@code @RequiresCapability}, which the generated
 * interfaces will carry (ADR-068, #171).
 * It sits beside the kernel, below {@code web}, so every module's {@code in/web} controller and
 * handler, and every job that logs a failure, use it without depending on {@code web}. Its types
 * stop at those adapters and {@code web}, and never reach a use case.
 */
@NullMarked
@NamedInterface("adapter.in.web")
package com.dispatchflow.shared.adapter.in.web;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
