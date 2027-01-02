package com.dispatchflow.web;

import com.dispatchflow.audit.application.api.AuditLog;
import com.dispatchflow.shared.adapter.in.web.HandlerOrder;
import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import com.dispatchflow.shared.adapter.in.web.ProblemItem.Place;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.ValueFreeException;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.web.security.Caller;
import com.dispatchflow.web.security.ConflictingPreconditions;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestCookieException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Answers a request that breaks the contract, and Spring MVC's own errors, with the contract's
 * {@code Problem} (ADR-140 decisions 5 and 9). It replaces Spring Boot's handler of Spring MVC's
 * errors, which stands back once a {@code ResponseEntityExceptionHandler} bean exists, and keeps
 * its choice of status and its {@code Allow} and {@code Accept} headers: it only replaces the body.
 *
 * <ul>
 *   <li>400 {@code INVALID_REQUEST}, with at least one item and at most the first {@link
 *       Problems#MAX_ITEMS}. The items are every failing field or parameter of a failed validation;
 *       or the first problem in an unreadable body; or the one parameter, header or part that is
 *       missing or doesn't parse; or the whole request, when no field or parameter can be named, as
 *       when Tomcat refuses the parameters;
 *   <li>413 {@code BODY_TOO_LARGE} for a body, an upload or a form body over its limit;
 *   <li>401 {@code ACCESS_TOKEN_REFUSED}, with exactly {@code WWW-Authenticate: Bearer}, for a 401 of
 *       Spring's own, such as a {@code ResponseStatusException};
 *   <li>404 {@code NO_SUCH_OPERATION}, 405, 406 and 415, each with a code of its own;
 *   <li>503 {@code TRY_AGAIN_LATER} for a timed-out asynchronous request, and 500 {@code
 *       UNEXPECTED_ERROR} for Spring's own server errors, a converter's failure to read or write a
 *       type among them;
 *   <li>500 {@code UNEXPECTED_ERROR} for a status the contract doesn't list, such as the 410 of a
 *       {@code ResponseStatusException}: only a bug makes one.
 * </ul>
 *
 * <p>It runs before the kernel's handler ({@link HandlerOrder#CONTRACT}), so a converter's
 * exception that wraps a refusal still answers 400. A 400 or a 413 is logged at WARN with its codes
 * and where each failed (a cut pointer, a parameter, the whole request, or for a key the client typed,
 * the object holding it), the first {@link Problems#MAX_ITEMS} of them and their count; a 503 at
 * WARN; a 401, 404, 405, 406 or 415 at INFO; and a 500 at ERROR. A refusal's line never carries a
 * value, a key the client typed or the exception's message. The line for Spring's own 500, and the
 * one for a status the contract doesn't list, carry the exception as a {@link ValueFreeException},
 * each type and frame of its chain and no message, since Spring's messages quote what they failed
 * on; Spring's own line for a response already committed is given that stand-in too (NFR-19,
 * ADR-170).
 *
 * <p>A changing call it refuses before its handler runs leaves one refused audit record, with the
 * answer's code and no records, written once every transaction of the call has ended (NFR-23,
 * ADR-150 decision 4). That holds for a 4xx of the request's own dispatch whose caller the access
 * interceptor kept, under {@code /api}, that may change something ({@link
 * Caller#canRequestChangeData}), and whose handler the call wrapper hadn't started: a 406 for an
 * answer the handler already produced writes no second record. A failed write answers 500, with an
 * ERROR line that carries the write's failure, the refusal's code and the type of the refusal's
 * exception, never that exception, whose message can quote a refused value. The failure isn't
 * thrown: an exception thrown here would leave only Spring's WARN line, and Spring would then
 * answer the original exception itself.
 */
@RestControllerAdvice
@Order(HandlerOrder.CONTRACT)
class ContractErrorHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ContractErrorHandler.class);

    private static final String STATUS = "status";
    private static final String CODE = "code";
    private static final String ITEMS = "items";
    private static final String ITEM_COUNT = "itemCount";
    // The exception's type, never its message: it tells apart the 400s that name no item.
    private static final String EXCEPTION = "exception";
    private static final String WHOLE_BODY = "";
    // How the log line names an item that has neither a pointer nor a parameter.
    private static final String WHOLE_REQUEST = "the whole request";
    // The items whose pointer ends in a key the client typed, which may be a name or a phone: the
    // log line names the object holding the key instead (ADR-165, NFR-19).
    private static final Set<String> CLIENTS_OWN_KEYS = Set.of(WebCodes.UNKNOWN_PROPERTY, WebCodes.DUPLICATE_PROPERTY);
    private static final String KEY_WITHIN = "a key within ";
    private static final String THE_BODY = "the body";
    private static final char POINTER_STEP = '/';

    private final AuditLog auditLog;
    private final Clock clock;

    /**
     * Creates the handler.
     *
     * @param auditLog where a refused changing call's record is written
     * @param clock the time each refused record carries
     */
    ContractErrorHandler(AuditLog auditLog, Clock clock) {
        this.auditLog = auditLog;
        this.clock = clock;
    }

    /**
     * Answers a body over {@link BodySizeLimit#MAX_BODY_BYTES} that {@link BodySizeLimit} refused
     * before a converter read it.
     */
    @ExceptionHandler(BodySizeLimit.BodyTooLarge.class)
    @Nullable
    ResponseEntity<Object> bodyTooLarge(BodySizeLimit.BodyTooLarge tooLarge, WebRequest request) {
        return handleExceptionInternal(tooLarge, null, new HttpHeaders(), HttpStatus.CONTENT_TOO_LARGE, request);
    }

    /**
     * Answers Tomcat's refusal of the request's parameters, thrown while Spring MVC reads them. For
     * a handler that takes a body, Spring MVC reads a form body's parameters before any converter,
     * so {@link BodySizeLimit} never sees a form body that Tomcat refuses. Tomcat throws the
     * refusal from its {@code getParameter} methods: with 400 for a query or form parameter that
     * fails to decode, for too many parameters and for a form body that can't be read, and with 413
     * for a form body over {@code server.tomcat.max-http-form-post-size}. Tomcat's 413 answers 413,
     * and every other code answers 400 for the whole request. A refusal thrown outside Spring MVC,
     * as by a servlet filter, reaches {@code TraceIdFilter} instead.
     *
     * <p>Its message quotes the parameter's name and value. The refusal's line names only its type,
     * and Spring's line for a response already committed is given a stand-in, as every exception
     * here is ({@link #handleExceptionInternal}).
     */
    @ExceptionHandler(InvalidParameterException.class)
    @Nullable
    ResponseEntity<Object> unreadableParameters(InvalidParameterException unreadable, WebRequest request) {
        HttpStatus status = unreadable.getErrorCode() == HttpStatus.CONTENT_TOO_LARGE.value()
                ? HttpStatus.CONTENT_TOO_LARGE
                : HttpStatus.BAD_REQUEST;
        return handleExceptionInternal(unreadable, null, new HttpHeaders(), status, request);
    }

    /** Answers a multipart body that can't be parsed; one over its limits answers 413 instead. */
    @ExceptionHandler(MultipartException.class)
    @Nullable
    ResponseEntity<Object> unreadableMultipart(MultipartException unreadable, WebRequest request) {
        return handleExceptionInternal(unreadable, null, new HttpHeaders(), HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Answers a call that sent both precondition headers to an operation that allows only one of
     * them (ADR-157).
     */
    @ExceptionHandler(ConflictingPreconditions.class)
    @Nullable
    ResponseEntity<Object> conflictingPreconditions(ConflictingPreconditions thrown, WebRequest request) {
        return handleExceptionInternal(thrown, null, new HttpHeaders(), HttpStatus.BAD_REQUEST, request);
    }

    /**
     * Answers a converter's failure that is neither an unreadable body nor an unwritable answer,
     * which Spring's own handler leaves out, such as Jackson's error for a type it refuses to write,
     * with 500. Jackson's message names the answer's reference chain, a map's keys included, so it is
     * logged as Spring's other server errors are (ADR-170). Spring binds the exception thrown to the
     * parameter, so an exception that no other handler takes, and whose cause is such a failure, is
     * answered the same way and logged under its own type.
     */
    @ExceptionHandler(HttpMessageConversionException.class)
    @Nullable
    ResponseEntity<Object> unconvertible(Exception thrown, WebRequest request) {
        return handleExceptionInternal(thrown, null, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    /**
     * Replaces the body Spring chose with the contract's, and keeps Spring's headers and its check
     * for a response already committed. A body over its limit that a converter wrapped answers 413,
     * whatever status Spring chose, and a status the contract doesn't list answers 500. A changing
     * call refused before its handler starts first leaves its refused audit record, and answers 500
     * when that write fails, as the class Javadoc says.
     *
     * <p>Spring is handed the exception's {@link ValueFreeException}: given a body, its base handler
     * reads the exception only to write its line for a response already committed, which quotes it
     * whole (ADR-170).
     */
    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            Exception thrown, @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        HttpStatusCode chosen = ContractBreaks.isBodyTooLarge(thrown) ? HttpStatus.CONTENT_TOO_LARGE : status;
        Optional<String> listed = WebCodes.forStatus(chosen.value());
        ValueFreeException valueFree = ValueFreeException.of(thrown);
        if (listed.isEmpty()) {
            log.atError()
                    .addKeyValue(STATUS, chosen.value())
                    .addKeyValue(EXCEPTION, thrown.getClass().getSimpleName())
                    .setCause(valueFree)
                    .log("Spring MVC chose a status the contract doesn't list");
            return super.handleExceptionInternal(
                    valueFree,
                    Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, WebCodes.UNEXPECTED_ERROR),
                    headers,
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    request);
        }
        String code = listed.get();
        try {
            recordTheRefusal(chosen, code, request);
        } catch (RuntimeException failed) {
            // The line names the refusal's type and code, never the exception itself: Spring's
            // messages quote the values it refused, such as a field's rejected value (NFR-19).
            log.atError()
                    .addKeyValue(STATUS, chosen.value())
                    .addKeyValue(CODE, code)
                    .addKeyValue(EXCEPTION, thrown.getClass().getSimpleName())
                    .setCause(failed)
                    .log("The refused audit record of a call that breaks the contract couldn't be written");
            return super.handleExceptionInternal(
                    valueFree,
                    Problems.of(HttpStatus.INTERNAL_SERVER_ERROR, WebCodes.UNEXPECTED_ERROR),
                    new HttpHeaders(),
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    request);
        }
        boolean invalid = chosen.value() == HttpStatus.BAD_REQUEST.value();
        List<ProblemItem> items = invalid ? itemsOf(thrown) : List.of();
        ProblemDetail problem = invalid ? Problems.invalidRequest(items) : Problems.of(chosen, code);
        log(thrown, valueFree, chosen, code, items);
        return super.handleExceptionInternal(
                valueFree, problem, withRetryOrChallengeHeader(headers, chosen), chosen, request);
    }

    /**
     * Writes the refused record of a changing call refused before its handler ran, as the class
     * Javadoc says, and nothing for any other answer.
     */
    private void recordTheRefusal(HttpStatusCode status, String code, WebRequest request) {
        if (!status.is4xxClientError() || !(request instanceof ServletWebRequest servlet)) {
            return;
        }
        HttpServletRequest http = servlet.getRequest();
        if (http.getDispatcherType() != DispatcherType.REQUEST
                || !Caller.canRequestChangeData(http)
                || CallWrapper.hasHandlerStarted(http)) {
            return;
        }
        Optional<Caller> caller = Caller.of(http);
        if (caller.isPresent()) {
            auditLog.recordRefusal(caller.get().call(), clock.now(), List.of(), code);
        }
    }

    /** The failing items of a 400, never none: the whole request when the exception names none. */
    private static List<ProblemItem> itemsOf(Exception thrown) {
        List<ProblemItem> items = namedItemsOf(thrown);
        return items.isEmpty() ? List.of(ContractBreaks.buildWholeRequestItem()) : items;
    }

    private static List<ProblemItem> namedItemsOf(Exception thrown) {
        return switch (thrown) {
            case HttpMessageNotReadableException unreadable -> ContractBreaks.toUnreadableBodyItems(unreadable);
            case MethodArgumentNotValidException invalid ->
                ContractBreaks.toInvalidFieldItems(invalid.getBindingResult());
            case HandlerMethodValidationException invalid -> ContractBreaks.toInvalidParameterItems(invalid);
            case MissingRequestHeaderException missing ->
                List.of(ProblemItem.atParameter(WebCodes.MISSING_PARAMETER, missing.getHeaderName(), Place.HEADER));
            case MissingRequestCookieException missing ->
                List.of(ProblemItem.atParameter(WebCodes.MISSING_PARAMETER, missing.getCookieName(), Place.COOKIE));
            case MissingServletRequestParameterException missing ->
                List.of(ProblemItem.atParameter(WebCodes.MISSING_PARAMETER, missing.getParameterName(), Place.QUERY));
            case TypeMismatchException mismatch -> List.of(ContractBreaks.toWrongTypeItem(mismatch));
            case MissingServletRequestPartException missing ->
                List.of(ContractBreaks.toMissingPartItem(missing.getRequestPartName()));
            case MultipartException unreadable -> List.of(ProblemItem.atPointer(WebCodes.UNREADABLE_BODY, WHOLE_BODY));
            case ConflictingPreconditions ignored ->
                List.of(ProblemItem.atParameter(WebCodes.INVALID_VALUE, HttpHeaders.IF_NONE_MATCH, Place.HEADER));
            default -> List.of();
        };
    }

    /** Spring's headers, with {@code Retry-After} on a 503 and the bare challenge on a 401. */
    private static HttpHeaders withRetryOrChallengeHeader(HttpHeaders headers, HttpStatusCode status) {
        int value = status.value();
        if (value != HttpStatus.SERVICE_UNAVAILABLE.value() && value != HttpStatus.UNAUTHORIZED.value()) {
            return headers;
        }
        HttpHeaders answered = new HttpHeaders();
        answered.addAll(headers);
        if (value == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            answered.set(HttpHeaders.RETRY_AFTER, String.valueOf(Race.RETRY_AFTER_SECONDS));
        } else {
            answered.set(HttpHeaders.WWW_AUTHENTICATE, Problems.BEARER_CHALLENGE);
        }
        return answered;
    }

    private static void log(
            Exception thrown,
            ValueFreeException valueFree,
            HttpStatusCode status,
            String code,
            List<ProblemItem> items) {
        int value = status.value();
        if (value == HttpStatus.SERVICE_UNAVAILABLE.value()) {
            log.atWarn().addKeyValue(CODE, code).log("An asynchronous request timed out");
        } else if (status.is5xxServerError()) {
            log.atError()
                    .addKeyValue(STATUS, value)
                    .addKeyValue(EXCEPTION, thrown.getClass().getSimpleName())
                    .setCause(valueFree)
                    .log("Spring MVC failed while serving a request");
        } else if (value == HttpStatus.BAD_REQUEST.value() || value == HttpStatus.CONTENT_TOO_LARGE.value()) {
            log.atWarn()
                    .addKeyValue(STATUS, value)
                    .addKeyValue(CODE, code)
                    .addKeyValue(
                            ITEMS,
                            items.stream()
                                    .limit(Problems.MAX_ITEMS)
                                    .map(ContractErrorHandler::describe)
                                    .toList())
                    .addKeyValue(ITEM_COUNT, items.size())
                    .addKeyValue(EXCEPTION, thrown.getClass().getSimpleName())
                    .log("Refused a request that breaks the contract");
        } else {
            log.atInfo()
                    .addKeyValue(STATUS, value)
                    .addKeyValue(CODE, code)
                    .log("Refused a request Spring MVC can't serve");
        }
    }

    /**
     * An item's code and where it failed, its cut pointer, its parameter or the whole request:
     * never a value, and never a key the client typed.
     */
    private static String describe(ProblemItem item) {
        ProblemItem.Parameter parameter = item.parameter();
        String pointer = item.pointer();
        String place;
        if (parameter != null) {
            place = parameter.name() + " in " + parameter.place().contractName();
        } else if (pointer != null && CLIENTS_OWN_KEYS.contains(item.code())) {
            place = describeKeyWithoutNamingIt(pointer);
        } else if (pointer != null) {
            place = pointer;
        } else {
            place = WHOLE_REQUEST;
        }
        return item.code() + " at " + place;
    }

    /**
     * Where a key the client chose sits, without the key. The answer's pointer ends in the key, or,
     * when it was cut, in an ancestor of it; either way the key lies within what is left once the
     * last token goes.
     */
    private static String describeKeyWithoutNamingIt(String pointer) {
        String object = pointer.substring(0, Math.max(pointer.lastIndexOf(POINTER_STEP), 0));
        return KEY_WITHIN + (object.isEmpty() ? THE_BODY : object);
    }
}
