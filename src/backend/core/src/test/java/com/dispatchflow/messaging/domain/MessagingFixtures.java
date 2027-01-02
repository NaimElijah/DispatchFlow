package com.dispatchflow.messaging.domain;

import com.dispatchflow.messaging.domain.message.RecipientPhone;
import com.dispatchflow.shared.FreshIds;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/** Values Messaging's tests share. Times are on 15 June 2027, when Israel is UTC+3. */
public final class MessagingFixtures {

    /** 10:00 in Israel. */
    public static final Instant TEN = Instant.parse("2027-06-15T07:00:00Z");

    /** The stop the fixtures' messages and rating questions are about. */
    public static final StopId STOP = StopId.of(uuid(1));
    /** An Israeli mobile, the recipient's phone unless a test names another. */
    public static final PhoneNumber MOBILE = PhoneNumber.parse("052-345-6789");
    /** An Israeli landline, which takes no message (FR-378). */
    public static final PhoneNumber LANDLINE = PhoneNumber.parse("03-123-4567");
    /** {@link #MOBILE} as a trigger's recipient. */
    public static final RecipientPhone TO_MOBILE = new RecipientPhone.Known(MOBILE);
    /** A second Israeli mobile, for a trigger that names another phone (ADR-117). */
    public static final PhoneNumber OTHER_MOBILE = PhoneNumber.parse("054-345-6789");
    /** {@link #OTHER_MOBILE} as a trigger's recipient. */
    public static final RecipientPhone TO_OTHER_MOBILE = new RecipientPhone.Known(OTHER_MOBILE);
    /** The company's name in {@link #conditions}. */
    public static final CompanyName COMPANY = CompanyName.of("Shefa Deliveries");
    /** The dispatch phone in {@link #conditions}, a landline. */
    public static final DispatchPhone DISPATCH = DispatchPhone.of(PhoneNumber.parse("03-555-1234"));

    private MessagingFixtures() {}

    /** Returns a fixed UUID that differs for each {@code n}. */
    public static UUID uuid(int n) {
        return UUID.fromString("0190a5e2-0000-7000-c000-%012d".formatted(n));
    }

    /** Returns the ID of message number {@code n}. */
    public static OutgoingMessageId messageId(int n) {
        return OutgoingMessageId.of(uuid(100 + n));
    }

    /** Returns a supply of the IDs of the messages numbered {@code ns}, drawn in that order. */
    public static FreshIds freshIds(int... ns) {
        return FreshIds.of(Arrays.stream(ns).mapToObj(n -> messageId(n).value()).toList());
    }

    /** Returns the time that many minutes after 10:00 in Israel. */
    public static Instant minutesAfterTen(int minutesAfterTen) {
        return TEN.plusSeconds(60L * minutesAfterTen);
    }

    /** An arrival carried forward from what happened on the route. */
    public static ProjectedArrival carriedForward(Instant at) {
        return new ProjectedArrival(at, ProjectedArrival.Basis.CARRIED_FORWARD);
    }

    /** A skipped stop's planned arrival, which only follows the clock (ADR-114). */
    public static ProjectedArrival planned(Instant at) {
        return new ProjectedArrival(at, ProjectedArrival.Basis.PLANNED);
    }

    /**
     * Returns the quarter hour that many minutes after 10:00.
     *
     * @throws com.dispatchflow.shared.StoredStateInvalid when the minutes are no multiple of 15
     */
    public static QuarterHour quarterHourAfterTen(int minutesAfterTen) {
        return new QuarterHour(minutesAfterTen(minutesAfterTen));
    }

    /** Messages on, the rating question off, Hebrew, the phone not opted out. */
    public static SendingConditions messagesOn() {
        return conditions(Switch.ON, Switch.OFF, PhoneConsent.MAY_BE_MESSAGED);
    }

    /**
     * Returns conditions with the switches and opt-out status given, the fixtures' company and
     * dispatch phone, and Hebrew.
     */
    public static SendingConditions conditions(Switch messages, Switch rating, PhoneConsent consent) {
        return new SendingConditions(messages, rating, DISPATCH, COMPANY, MessageLanguage.HEBREW, consent);
    }

    /** Returns a wording as {@link #messagesOn} writes it: in Hebrew, after the company's name. */
    public static MessageText text(Wording wording) {
        return messagesOn().write(wording);
    }
}
