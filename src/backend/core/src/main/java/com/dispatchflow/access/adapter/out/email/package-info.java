/**
 * Access's email adapter (ADR-130), once the email links are built: it implements {@code
 * EmailSender}, through Amazon SES, and through Mailpit in development and tests.
 */
@NullMarked
package com.dispatchflow.access.adapter.out.email;

import org.jspecify.annotations.NullMarked;
