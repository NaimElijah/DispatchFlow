package com.dispatchflow.planning.adapter.out.optimizer;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Stops reading an optimizer's answer past a size no answer reaches, so a broken or hostile answer
 * can't hold the lane's worker or run the core out of memory: Jackson bounds no document's size,
 * and Spring reads an error's whole body before the adapter sees it. A day of the largest plan
 * answers in well under a megabyte, so the limit is far above any real answer.
 *
 * <p>Past the limit, reading the body closes the connection and throws {@link AnswerTooLarge}, an
 * {@link IOException}, which the client reports as an answer it couldn't read. Closing it matters:
 * Spring drains what is left of a body it drops, which for one without end lasts until the timeout.
 */
final class AnswerSizeLimit implements ClientHttpRequestInterceptor {

    /**
     * The most bytes of an answer the core reads: 4 MiB. An answer of empty objects takes over twenty
     * times its length in memory once parsed, so the limit also keeps that within a small heap.
     */
    static final long LARGEST_ANSWER_BYTES = 4L * 1024 * 1024;

    private final long limit;

    /**
     * Creates the interceptor.
     *
     * @param limit the most bytes of a body it lets be read
     */
    AnswerSizeLimit(long limit) {
        this.limit = limit;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        return new LimitedResponse(execution.execute(request, body), limit);
    }

    /** An answer past the limit. Its message names the limit, never the answer. */
    static final class AnswerTooLarge extends IOException {

        AnswerTooLarge(long limit) {
            super("the optimizer's answer is longer than " + limit + " bytes");
        }
    }

    /** The response, with its body limited. */
    private static final class LimitedResponse implements ClientHttpResponse {

        private final ClientHttpResponse response;
        private final long limit;

        private LimitedResponse(ClientHttpResponse response, long limit) {
            this.response = response;
            this.limit = limit;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return response.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return response.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return response.getHeaders();
        }

        @Override
        public InputStream getBody() throws IOException {
            return new LimitedStream(response.getBody(), limit);
        }

        @Override
        public void close() {
            response.close();
        }
    }

    /** A stream that closes and throws once more than its limit of bytes is read from it. */
    private static final class LimitedStream extends FilterInputStream {

        private final long limit;
        private long read;

        private LimitedStream(InputStream in, long limit) {
            super(in);
            this.limit = limit;
        }

        @Override
        public int read() throws IOException {
            int next = super.read();
            if (next != -1) {
                countAgainstLimit(1);
            }
            return next;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int count = super.read(buffer, offset, length);
            if (count > 0) {
                countAgainstLimit(count);
            }
            return count;
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = super.skip(n);
            countAgainstLimit(skipped);
            return skipped;
        }

        private void countAgainstLimit(long bytes) throws IOException {
            read += bytes;
            if (read > limit) {
                in.close();
                throw new AnswerTooLarge(limit);
            }
        }
    }
}
