package com.dispatchflow.archfixture.alpha.events;

import com.dispatchflow.shared.DomainEvent;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.PhoneNumber;
import java.time.Instant;

/**
 * DL §7.3: an array would hide its elements from the {@code PersonalData} check, so the rule
 * refuses it for being an array.
 */
public record EventWithAPhoneArray(EventId eventId, Instant occurredAt, PhoneNumber[] phones) implements DomainEvent {}
