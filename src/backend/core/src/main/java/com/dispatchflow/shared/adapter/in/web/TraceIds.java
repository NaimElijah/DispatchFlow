package com.dispatchflow.shared.adapter.in.web;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.function.Consumer;
import org.slf4j.MDC;

/**
 * Makes a fresh W3C trace-id, for a request that brought no valid {@code traceparent}, for a
 * problem made outside a traced request, and for a server step that no request started, such as
 * Access's startup seed (ADR-140 decision 8). It also reads the running request's ID. It sits
 * beside {@link Problems}, so {@code web}'s trace filter and the factory make the same kind of ID.
 */
public final class TraceIds {

    // A W3C trace-id is 16 bytes, written as 32 lower-case hex digits.
    private static final int TRACE_ID_BYTES = 16;
    // Strong randomness: a client sees the ID in every problem body, so it must not let one guess
    // another request's ID.
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_CASE_HEX = HexFormat.of();

    private TraceIds() {}

    /**
     * The running request's trace ID, as {@code web}'s trace filter put it in the MDC under {@link
     * Problems#TRACE_ID}, for a caller's context or an audit record, which may not do without one.
     *
     * @return 32 lower-case hex digits
     * @throws IllegalStateException when the MDC holds none, which means the trace filter didn't run
     *     for this request
     */
    public static String ofTheRunningRequest() {
        String traceId = MDC.get(Problems.TRACE_ID);
        if (traceId == null) {
            throw new IllegalStateException("No trace ID in the MDC: the trace filter didn't run for this call");
        }
        return traceId;
    }

    /**
     * A random 128-bit trace-id, never all zeros, which W3C Trace Context and {@code
     * audit.domain.TraceId} refuse.
     *
     * @return 32 lower-case hex digits
     */
    public static String generate() {
        return generate(RANDOM::nextBytes);
    }

    /**
     * A trace-id from a given source of bytes, drawn again while it is all zeros, for tests: the
     * strong source makes an all-zero draw too rare to test through {@link #generate()}.
     *
     * @param source fills a 16-byte array with the next draw
     * @return 32 lower-case hex digits, never all zeros
     */
    static String generate(Consumer<byte[]> source) {
        byte[] traceId = new byte[TRACE_ID_BYTES];
        do {
            source.accept(traceId);
        } while (isAllZeros(traceId));
        return LOWER_CASE_HEX.formatHex(traceId);
    }

    private static boolean isAllZeros(byte[] bytes) {
        for (byte value : bytes) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }
}
