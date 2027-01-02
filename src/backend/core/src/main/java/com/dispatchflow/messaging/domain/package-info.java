/**
 * The Recipient Messaging context's domain (DL §4.6): the messages to one stop's recipient and the
 * rules on which go and how often, the rating requests that read the recipients' replies, the
 * opt-out history of each phone, and the company's messaging settings.
 *
 * <p>It is pure (DL §3.9): it sends no SMS and hashes no phone. Once the provider and hashing
 * adapters are built, the first reports what happened to a send, and the second hands it a {@link
 * com.dispatchflow.messaging.domain.PhoneHash}. Decisions no document had settled are in ADR-108,
 * which later ADRs, such as ADR-117, amend.
 */
@NullMarked
package com.dispatchflow.messaging.domain;

import org.jspecify.annotations.NullMarked;
