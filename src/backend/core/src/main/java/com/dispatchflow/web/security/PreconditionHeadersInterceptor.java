package com.dispatchflow.web.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Enforces the one rule ADR-157 decision 1 leaves to each operation that takes its own {@code
 * If-Match}/{@code If-None-Match} pair, such as {@code addDepot} and {@code addVehicle} (#210's
 * roster calls take the same pair, so they get this for free): exactly one of the two is sent. A
 * generated handler method takes both as optional {@code @RequestHeader}s, and the contract's
 * pattern already refuses an {@code If-None-Match} other than {@code *}, so this adds only the
 * "neither" and "both" cases.
 *
 * <p>It runs after {@link AccessInterceptor}, so the caller is kept before it throws, and before the
 * handler, so {@code ContractErrorHandler} records the refused changing call (NFR-23, ADR-150
 * decision 4): neither sends a {@link MissingRequestHeaderException} for {@code If-Match}, answered
 * 400 with a {@code MISSING_PARAMETER} item; both send a {@link ConflictingPreconditions}, answered
 * 400 with an {@code INVALID_VALUE} item naming {@code If-None-Match}.
 */
@Component
class PreconditionHeadersInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws MissingRequestHeaderException {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        MethodParameter ifMatch = findHeaderParameter(method, HttpHeaders.IF_MATCH);
        if (ifMatch == null || findHeaderParameter(method, HttpHeaders.IF_NONE_MATCH) == null) {
            return true;
        }
        boolean hasIfMatch = request.getHeader(HttpHeaders.IF_MATCH) != null;
        boolean hasIfNoneMatch = request.getHeader(HttpHeaders.IF_NONE_MATCH) != null;
        if (hasIfMatch == hasIfNoneMatch) {
            if (hasIfMatch) {
                throw new ConflictingPreconditions();
            }
            throw new MissingRequestHeaderException(HttpHeaders.IF_MATCH, ifMatch);
        }
        return true;
    }

    /** The handler method's {@code @RequestHeader} parameter for the header, or null when it takes none. */
    private static @Nullable MethodParameter findHeaderParameter(HandlerMethod method, String header) {
        for (MethodParameter parameter : method.getMethodParameters()) {
            RequestHeader annotation = parameter.getParameterAnnotation(RequestHeader.class);
            if (annotation != null && header.equalsIgnoreCase(nameOf(annotation, parameter))) {
                return parameter;
            }
        }
        return null;
    }

    private static String nameOf(RequestHeader annotation, MethodParameter parameter) {
        if (!annotation.value().isEmpty()) {
            return annotation.value();
        }
        if (!annotation.name().isEmpty()) {
            return annotation.name();
        }
        String parameterName = parameter.getParameterName();
        return parameterName == null ? "" : parameterName;
    }
}
