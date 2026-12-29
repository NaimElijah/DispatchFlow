package com.dispatchflow.web.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.method.HandlerMethod;

/**
 * {@link PreconditionHeadersInterceptor} in isolation (ADR-157 decision 1): a handler that takes
 * the {@code If-Match}/{@code If-None-Match} pair is refused when it sends neither or both, and
 * every other case — exactly one header, a handler that takes no pair, or a non-method handler —
 * is let through to where the generated validation and the handler decide.
 */
class PreconditionHeadersInterceptorTest {

    private final PreconditionHeadersInterceptor interceptor = new PreconditionHeadersInterceptor();

    @SuppressWarnings("unused")
    static class Handlers {
        void takesThePair(
                @RequestHeader(HttpHeaders.IF_MATCH) Optional<String> ifMatch,
                @RequestHeader(HttpHeaders.IF_NONE_MATCH) Optional<String> ifNoneMatch) {}

        void takesOnlyIfMatch(@RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {}
    }

    @Test
    void GivenAHandlerTakingThePair_WhenNeitherHeaderIsSent_ThenMissingIfMatch() {
        assertThatThrownBy(() -> preHandle(request(null, null), "takesThePair"))
                .isInstanceOfSatisfying(
                        MissingRequestHeaderException.class,
                        missing -> assertThat(missing.getHeaderName()).isEqualTo(HttpHeaders.IF_MATCH));
    }

    @Test
    void GivenAHandlerTakingThePair_WhenBothHeadersAreSent_ThenConflictingPreconditions() {
        assertThatThrownBy(() -> preHandle(request("\"0\"", "*"), "takesThePair"))
                .isInstanceOf(ConflictingPreconditions.class);
    }

    @Test
    void GivenAHandlerTakingThePair_WhenOnlyIfMatchIsSent_ThenItIsLetThrough() throws Exception {
        assertThat(preHandle(request("\"0\"", null), "takesThePair")).isTrue();
    }

    @Test
    void GivenAHandlerTakingThePair_WhenOnlyIfNoneMatchIsSent_ThenItIsLetThrough() throws Exception {
        assertThat(preHandle(request(null, "*"), "takesThePair")).isTrue();
    }

    @Test
    void GivenAHandlerThatTakesNoPair_WhenNeitherHeaderIsSent_ThenItIsLetThrough() throws Exception {
        assertThat(preHandle(request(null, null), "takesOnlyIfMatch")).isTrue();
    }

    @Test
    void GivenAHandlerThatIsNotAMethod_WhenCalled_ThenItIsLetThrough() throws Exception {
        assertThat(interceptor.preHandle(request(null, null), new MockHttpServletResponse(), "a-router-function"))
                .isTrue();
    }

    private boolean preHandle(HttpServletRequest request, String method) throws Exception {
        Method target = Handlers.class.getDeclaredMethod(
                method,
                method.equals("takesThePair")
                        ? new Class<?>[] {Optional.class, Optional.class}
                        : new Class<?>[] {String.class});
        return interceptor.preHandle(request, new MockHttpServletResponse(), new HandlerMethod(new Handlers(), target));
    }

    private static MockHttpServletRequest request(String ifMatch, String ifNoneMatch) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (ifMatch != null) {
            request.addHeader(HttpHeaders.IF_MATCH, ifMatch);
        }
        if (ifNoneMatch != null) {
            request.addHeader(HttpHeaders.IF_NONE_MATCH, ifNoneMatch);
        }
        return request;
    }
}
