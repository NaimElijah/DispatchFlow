/**
 * Recipient Messaging's published language (DL §7.2, §7.3). Its one event carries kernel IDs, an
 * instant and the rating's number, never a phone, a reply's text or a comment.
 */
@NullMarked
@NamedInterface("events")
package com.dispatchflow.messaging.events;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
