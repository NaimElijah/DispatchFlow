/**
 * Recipient Messaging's SMS adapter (ADR-031, ADR-130), once sending is built: it implements
 * {@code SmsGateway}, through the Israeli provider in production and a fake in every other
 * environment.
 */
@NullMarked
package com.dispatchflow.messaging.adapter.out.sms;

import org.jspecify.annotations.NullMarked;
