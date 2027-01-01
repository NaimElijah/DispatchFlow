package com.dispatchflow.shared.adapter.in.web;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * An exception's stand-in on a log line, keeping what locates a bug and nothing a client sent.
 * Spring MVC's exceptions, and the converters', editors' and serializers' beneath them, quote what
 * they failed on in their messages: a refused value, a parameter, a field of an answer (NFR-19).
 * The stand-in keeps the original's chain, each exception's type and stack trace, and drops every
 * message (ADR-170).
 *
 * <p>Each exception of the chain becomes one whose message is that exception's class name, and
 * whose stack trace is that exception's own. Its cause and its suppressed exceptions are mirrored
 * the same way, so a log line still prints every frame, and each {@code Caused by} names the
 * original's type in its message. A cause or a suppressed exception already met in the chain, in a
 * loop or as a cause two branches share, is left out without a marker, so a chain that loops back
 * ends and each exception's frames print once.
 *
 * <p>It sits beside {@link TraceIds}, below {@code web}, so every adapter logs an exception the same
 * way: {@code web}'s handlers, and a module's job, such as Planning's solve worker (ADR-187).
 */
public final class ValueFreeException extends RuntimeException {

    private ValueFreeException(String type, @Nullable ValueFreeException cause) {
        super(type, cause);
    }

    /**
     * Mirrors an exception's chain with every message dropped.
     *
     * @param original the exception to stand in for, as thrown
     * @return its stand-in, whose message names the original's class, with the original's stack
     *     trace and stand-ins of its cause and suppressed exceptions
     */
    public static ValueFreeException of(Throwable original) {
        return copyWithoutMessages(original, Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static ValueFreeException copyWithoutMessages(Throwable original, Set<Throwable> met) {
        met.add(original);
        Throwable cause = original.getCause();
        ValueFreeException standIn = new ValueFreeException(
                original.getClass().getName(),
                cause == null || met.contains(cause) ? null : copyWithoutMessages(cause, met));
        standIn.setStackTrace(original.getStackTrace());
        for (Throwable suppressed : original.getSuppressed()) {
            if (!met.contains(suppressed)) {
                standIn.addSuppressed(copyWithoutMessages(suppressed, met));
            }
        }
        return standIn;
    }

    /** Records no stack trace of its own: its frames are the original's, set once it is made. */
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}
