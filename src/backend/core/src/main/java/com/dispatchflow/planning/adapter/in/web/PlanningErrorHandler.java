package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.planning.application.port.out.RoadNetworkUnavailable;
import com.dispatchflow.shared.adapter.in.web.HandlerOrder;
import com.dispatchflow.shared.adapter.in.web.Problems;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Answers {@link RoadNetworkUnavailable} with a 503 and a {@code Retry-After}, before {@code web}'s
 * handlers are asked (ADR-142). The road network being down is something a client waits out, not a
 * defect, so it is logged at WARN with the adapter's reason, which never holds a point (NFR-19).
 */
@RestControllerAdvice
@Order(HandlerOrder.MODULE)
class PlanningErrorHandler {

    /**
     * How long a client waits before it asks for a line again: about what a restarted road network
     * needs, and long enough that a map of 30 routes doesn't press on one that is down.
     */
    static final int RETRY_AFTER_SECONDS = 30;

    private static final Logger log = LoggerFactory.getLogger(PlanningErrorHandler.class);

    @ExceptionHandler(RoadNetworkUnavailable.class)
    ResponseEntity<ProblemDetail> roadNetworkUnavailable(RoadNetworkUnavailable unavailable) {
        log.atWarn()
                .addKeyValue("code", unavailable.code())
                .addKeyValue("reason", unavailable.getMessage())
                .log("The road network gave no usable answer to a call");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(RETRY_AFTER_SECONDS))
                .body(Problems.of(HttpStatus.SERVICE_UNAVAILABLE, unavailable.code()));
    }
}
