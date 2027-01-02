/**
 * The folder for the registry of open event streams, which goes here once the event stream is built
 * (#193, ADR-140): {@code web.stream} registers each stream it opens with the registry, and
 * Planning's and Live Operations' {@code sse} adapters send their live updates through it. The
 * folder sits beside the kernel, below {@code web}, so those adapters reach it without depending on
 * {@code web}.
 *
 * <p>The registry holds kernel types only, such as {@code AccountId} and {@code SessionId}, never a
 * module's, because {@code ApplicationRules} rule 11 keeps it off the modules. So each module's
 * {@code sse} adapter picks the recipients of an event, through Access's {@code api}, before it
 * sends (ADR-140).
 */
@NullMarked
@NamedInterface("adapter.out.sse")
package com.dispatchflow.shared.adapter.out.sse;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
