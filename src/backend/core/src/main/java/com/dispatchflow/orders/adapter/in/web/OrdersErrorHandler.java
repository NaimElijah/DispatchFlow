package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.orders.adapter.in.web.importfile.FileRefusal;
import com.dispatchflow.shared.adapter.in.web.HandlerOrder;
import com.dispatchflow.shared.adapter.in.web.Problems;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Answers Customers &amp; Orders' own web exceptions, before {@code web}'s handlers are asked
 * (ADR-142). An upload with a part besides its one file answers 400 {@code INVALID_REQUEST}, naming
 * that part. A file the import's reader refused answers 422 with the reader's code and params, but
 * for one over 5 MB, which answers 413 {@code BODY_TOO_LARGE} as the multipart cap does (client-api
 * {@code CLAUDE.md}). The params never hold a cell's text (NFR-19).
 */
@RestControllerAdvice
@Order(HandlerOrder.MODULE)
class OrdersErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(OrdersErrorHandler.class);

    /** Answers 400 {@code INVALID_REQUEST} naming the extra part, and logs the status and code. */
    @ExceptionHandler(UploadPartsRefused.class)
    ResponseEntity<ProblemDetail> uploadPartsRefused(UploadPartsRefused refused) {
        log.atInfo()
                .addKeyValue("status", HttpStatus.BAD_REQUEST.value())
                .addKeyValue("code", Problems.INVALID_REQUEST)
                .log("Refused a call");
        return ResponseEntity.badRequest().body(Problems.invalidRequest(List.of(refused.extraPart())));
    }

    @ExceptionHandler(ImportFileRefused.class)
    ResponseEntity<ProblemDetail> importFileRefused(ImportFileRefused refused) {
        FileRefusal refusal = refused.refusal();
        HttpStatus status = refusal.reason() == FileRefusal.Reason.TOO_LARGE
                ? HttpStatus.CONTENT_TOO_LARGE
                : HttpStatus.UNPROCESSABLE_CONTENT;
        // As every other refusal, a line support can find by the request's trace ID: the code
        // alone, since the params name only a column, a position, a row or a limit, never a cell
        // (NFR-19).
        log.atInfo()
                .addKeyValue("status", status.value())
                .addKeyValue("code", refusal.code())
                .log("Refused a call");
        return ResponseEntity.status(status).body(Problems.of(status, refusal.code(), refusal.params()));
    }
}
