package com.dispatchflow.orders.adapter.out.geocoding;

import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.function.Supplier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * Builds something whose HTTP client trusts WireMock's https port, for the tests of {@code real}
 * mode, which refuses any URL but https. Esri's client takes the JVM's default TLS context when it
 * is built, so this sets a context that trusts any certificate, WireMock's self-signed one naming no
 * host, only while the build runs, and puts the usual one back after.
 */
final class TrustingWireMock {

    private TrustingWireMock() {}

    /**
     * Builds under the trusting context.
     *
     * @param build what to build, such as the geocoding adapter
     * @param <T> what it builds
     * @return what it built
     */
    static <T> T build(Supplier<T> build) {
        try {
            SSLContext usual = SSLContext.getDefault();
            SSLContext.setDefault(trustingAny());
            try {
                return build.get();
            } finally {
                SSLContext.setDefault(usual);
            }
        } catch (GeneralSecurityException failed) {
            throw new IllegalStateException("No TLS context for the https WireMock", failed);
        }
    }

    /** An extended trust manager checks the host itself, so one that trusts all skips that too. */
    private static SSLContext trustingAny() throws GeneralSecurityException {
        TrustManager trustAll = new X509ExtendedTrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) {}

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {}

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {}

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {}

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {trustAll}, new SecureRandom());
        return context;
    }
}
