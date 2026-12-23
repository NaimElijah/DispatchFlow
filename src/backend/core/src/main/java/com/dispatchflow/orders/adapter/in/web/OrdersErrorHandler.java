package com.dispatchflow.orders.adapter.in.web;

import com.dispatchflow.orders.adapter.in.web.importfile.FileRefusal;
import com.dispatchflow.shared.adapter.in.web.HandlerOrder;
import com.dispatchflow.shared.adapter.in.web.Problems;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Answers Customers &amp; Orders' own web exceptions, before {@code web}'s handlers are asked
 * (ADR-142). A file the import's reader refused is a refused rule, 422 with the reader's code and
 * params, but for one over 5 MB, which answers 413 {@code BODY_TOO_LARGE} as the multipart cap
 * does (client-api {@code CLAUDE.md}, #140). Its params never hold a cell's text (NFR-19), and it is
 * not logged: its audit record already holds its code.
 */
@RestControllerAdvice
@Order(HandlerOrder.MODULE)
class OrdersErrorHandler {

    @ExceptionHandler(ImportFileRefused.class)
    ResponseEntity<ProblemDetail> importFileRefused(ImportFileRefused refused) {
        FileRefusal refusal = refused.refusal();
        HttpStatus status = refusal.reason() == FileRefusal.Reason.TOO_LARGE
                ? HttpStatus.CONTENT_TOO_LARGE
                : HttpStatus.UNPROCESSABLE_CONTENT;
        return ResponseEntity.status(status).body(Problems.of(status, refusal.code(), refusal.params()));
    }
}
