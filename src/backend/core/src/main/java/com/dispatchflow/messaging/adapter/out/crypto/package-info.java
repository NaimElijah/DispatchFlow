/**
 * Recipient Messaging's hashing adapter (ADR-130), once opt-outs are built: it implements {@code
 * PhoneHasher} as a keyed hash through the JDK's {@code Mac}.
 */
@NullMarked
package com.dispatchflow.messaging.adapter.out.crypto;

import org.jspecify.annotations.NullMarked;
