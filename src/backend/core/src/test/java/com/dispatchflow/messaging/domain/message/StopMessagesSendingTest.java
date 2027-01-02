package com.dispatchflow.messaging.domain.message;

import static com.dispatchflow.messaging.domain.MessagingFixtures.MOBILE;
import static com.dispatchflow.messaging.domain.MessagingFixtures.OTHER_MOBILE;
import static com.dispatchflow.messaging.domain.MessagingFixtures.STOP;
import static com.dispatchflow.messaging.domain.MessagingFixtures.TEN;
import static com.dispatchflow.messaging.domain.MessagingFixtures.TO_MOBILE;
import static com.dispatchflow.messaging.domain.MessagingFixtures.TO_OTHER_MOBILE;
import static com.dispatchflow.messaging.domain.MessagingFixtures.messageId;
import static com.dispatchflow.messaging.domain.MessagingFixtures.minutesAfterTen;
import static com.dispatchflow.messaging.domain.message.MessageDescription.everyMessageOf;
import static com.dispatchflow.messaging.domain.message.StopMessagesBuilder.aStopMessages;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.dispatchflow.messaging.domain.MessagingError.MessageNotClaimable;
import com.dispatchflow.messaging.domain.MessagingError.MessageNotSending;
import com.dispatchflow.messaging.domain.MessagingError.UnknownMessage;
import com.dispatchflow.messaging.domain.PhoneConsent;
import com.dispatchflow.messaging.domain.RatingQuestion;
import com.dispatchflow.messaging.domain.message.MessageState.DropCause;
import com.dispatchflow.messaging.domain.message.StopMessages.Claim;
import com.dispatchflow.messaging.domain.message.StopMessages.ProviderRepeats;
import com.dispatchflow.shared.DomainError;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A message's lifecycle under the sender (DL §9.5): claim, the provider's answer, unknown outcomes
 * (NFR-198), the 15-minute drop (NFR-190), the daily cap (NFR-196), the rating question an
 * acceptance opens, and the end of the messages' retention.
 */
class StopMessagesSendingTest {

    private static final ProviderReference REFERENCE = new ProviderReference("provider-1");
    private static final DailySendCap ROOM = new DailySendCap(0);
    private static final Instant SOON = minutesAfterTen(5);
    private static final MessageState ACCEPTED_TODAY = new MessageState.Accepted(minutesAfterTen(1), REFERENCE);

    private static void assertRefusedUnchanged(StopMessages messages, ThrowingCallable call, DomainError expected) {
        List<MessageDescription> before = everyMessageOf(messages);

        assertRefused(call, expected);

        assertThat(everyMessageOf(messages)).isEqualTo(before);
        assertThat(messages.pendingEvents()).isEmpty();
    }

    private static MessageState stateOf(StopMessages messages) {
        return messages.messages().get(0).state();
    }

    // --- the lifecycle: every state against every command

    enum State {
        PENDING,
        SENDING,
        ACCEPTED,
        UNKNOWN,
        DROPPED,
        DROPPED_STALE_WHILE_SENDING
    }

    interface Command {
        void run(StopMessages messages);
    }

    private static MessageState stateFor(State state) {
        return switch (state) {
            case PENDING -> new MessageState.Pending(TEN);
            case SENDING -> new MessageState.Sending(minutesAfterTen(1));
            case ACCEPTED -> new MessageState.Accepted(minutesAfterTen(1), REFERENCE);
            case UNKNOWN -> new MessageState.Unknown(minutesAfterTen(1));
            case DROPPED -> new MessageState.Dropped(minutesAfterTen(1), DropCause.REFUSED);
            case DROPPED_STALE_WHILE_SENDING ->
                new MessageState.Dropped(minutesAfterTen(16), DropCause.STALE_WHILE_SENDING);
        };
    }

    private static StopMessages messagesInState(State state) {
        return aStopMessages().withOutForDelivery(1, stateFor(state)).build();
    }

    static Stream<Arguments> lifecycle() {
        Command claim = messages -> messages.claim(messageId(1), ROOM, PhoneConsent.MAY_BE_MESSAGED, SOON);
        Command accept = messages -> messages.markAccepted(messageId(1), REFERENCE, SOON);
        Command refuse = messages -> messages.dropRefused(messageId(1), SOON);
        Command retryable =
                messages -> messages.markOutcomeUnknown(messageId(1), ProviderRepeats.DROPPED_BY_REFERENCE, SOON);
        Command notRetryable = messages -> messages.markOutcomeUnknown(messageId(1), ProviderRepeats.NOT_DROPPED, SOON);
        Command dropStale = messages -> messages.dropStale(minutesAfterTen(16));
        DomainError notClaimable = new MessageNotClaimable(messageId(1));
        DomainError notSending = new MessageNotSending(messageId(1));
        MessageState sending = new MessageState.Sending(SOON);
        MessageState accepted = new MessageState.Accepted(SOON, REFERENCE);
        MessageState refused = new MessageState.Dropped(SOON, DropCause.REFUSED);
        MessageState unknown = new MessageState.Unknown(SOON);
        MessageState lost = new MessageState.Dropped(SOON, DropCause.OUTCOME_UNKNOWN);
        MessageState stale = new MessageState.Dropped(minutesAfterTen(16), DropCause.STALE);
        MessageState staleWhileSending = new MessageState.Dropped(minutesAfterTen(16), DropCause.STALE_WHILE_SENDING);
        MessageState staleUnknown = new MessageState.Dropped(minutesAfterTen(16), DropCause.OUTCOME_UNKNOWN);
        return Stream.of(
                Arguments.of(State.PENDING, "claim", claim, sending, null),
                Arguments.of(State.PENDING, "accepted", accept, null, notSending),
                Arguments.of(State.PENDING, "refused", refuse, null, notSending),
                Arguments.of(State.PENDING, "unknown, retryable", retryable, null, notSending),
                Arguments.of(State.PENDING, "unknown, not retryable", notRetryable, null, notSending),
                Arguments.of(State.PENDING, "drop stale", dropStale, stale, null),
                Arguments.of(State.SENDING, "claim", claim, null, notClaimable),
                Arguments.of(State.SENDING, "accepted", accept, accepted, null),
                Arguments.of(State.SENDING, "refused", refuse, refused, null),
                Arguments.of(State.SENDING, "unknown, retryable", retryable, unknown, null),
                Arguments.of(State.SENDING, "unknown, not retryable", notRetryable, lost, null),
                Arguments.of(State.SENDING, "drop stale", dropStale, staleWhileSending, null),
                Arguments.of(State.ACCEPTED, "claim", claim, null, notClaimable),
                Arguments.of(State.ACCEPTED, "accepted", accept, null, notSending),
                Arguments.of(State.ACCEPTED, "refused", refuse, null, notSending),
                Arguments.of(State.ACCEPTED, "unknown, retryable", retryable, null, notSending),
                Arguments.of(State.ACCEPTED, "unknown, not retryable", notRetryable, null, notSending),
                Arguments.of(
                        State.ACCEPTED,
                        "drop stale",
                        dropStale,
                        new MessageState.Accepted(minutesAfterTen(1), REFERENCE),
                        null),
                Arguments.of(State.UNKNOWN, "claim", claim, sending, null),
                Arguments.of(State.UNKNOWN, "accepted", accept, null, notSending),
                Arguments.of(State.UNKNOWN, "refused", refuse, null, notSending),
                Arguments.of(State.UNKNOWN, "unknown, retryable", retryable, null, notSending),
                Arguments.of(State.UNKNOWN, "unknown, not retryable", notRetryable, null, notSending),
                Arguments.of(State.UNKNOWN, "drop stale", dropStale, staleUnknown, null),
                Arguments.of(State.DROPPED, "claim", claim, null, notClaimable),
                Arguments.of(State.DROPPED, "accepted", accept, null, notSending),
                Arguments.of(State.DROPPED, "refused", refuse, null, notSending),
                Arguments.of(State.DROPPED, "unknown, retryable", retryable, null, notSending),
                Arguments.of(State.DROPPED, "unknown, not retryable", notRetryable, null, notSending),
                Arguments.of(
                        State.DROPPED,
                        "drop stale",
                        dropStale,
                        new MessageState.Dropped(minutesAfterTen(1), DropCause.REFUSED),
                        null),
                Arguments.of(State.DROPPED_STALE_WHILE_SENDING, "claim", claim, null, notClaimable),
                Arguments.of(State.DROPPED_STALE_WHILE_SENDING, "accepted", accept, accepted, null),
                Arguments.of(State.DROPPED_STALE_WHILE_SENDING, "refused", refuse, null, notSending),
                Arguments.of(State.DROPPED_STALE_WHILE_SENDING, "unknown, retryable", retryable, null, notSending),
                Arguments.of(
                        State.DROPPED_STALE_WHILE_SENDING, "unknown, not retryable", notRetryable, null, notSending),
                Arguments.of(
                        State.DROPPED_STALE_WHILE_SENDING,
                        "drop stale",
                        dropStale,
                        new MessageState.Dropped(minutesAfterTen(16), DropCause.STALE_WHILE_SENDING),
                        null));
    }

    @ParameterizedTest(name = "{0} message, {1}")
    @MethodSource("lifecycle")
    void GivenAMessageInEachState_WhenEachSenderCommandRuns_ThenItReachesTheAllowedStateOrRefusesWithTheNamedError(
            State state, String name, Command command, MessageState reached, DomainError error) {
        StopMessages messages = messagesInState(state);

        if (error != null) {
            assertRefusedUnchanged(messages, () -> command.run(messages), error);
        } else {
            command.run(messages);
            assertThat(stateOf(messages)).isEqualTo(reached);
            assertThat(messages.pendingEvents()).isEmpty();
        }
    }

    // --- refusals, on every command that has them

    static Stream<Arguments> everySenderCommand() {
        return Stream.of(
                Arguments.of("claim", (Command) m -> m.claim(messageId(9), ROOM, PhoneConsent.MAY_BE_MESSAGED, SOON)),
                Arguments.of("accepted", (Command) m -> m.markAccepted(messageId(9), REFERENCE, SOON)),
                Arguments.of("refused", (Command) m -> m.dropRefused(messageId(9), SOON)),
                Arguments.of("outcome unknown", (Command)
                        m -> m.markOutcomeUnknown(messageId(9), ProviderRepeats.DROPPED_BY_REFERENCE, SOON)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("everySenderCommand")
    void GivenAStopWithoutTheMessage_WhenTheSenderNamesIt_ThenUnknownMessage(String name, Command command) {
        StopMessages messages = messagesInState(State.PENDING);

        assertRefusedUnchanged(messages, () -> command.run(messages), new UnknownMessage(messageId(9)));
    }

    @ParameterizedTest
    @MethodSource("notClaimableStates")
    void GivenAMessageNeitherPendingNorUnknown_WhenClaimed_ThenMessageNotClaimable(State state) {
        StopMessages messages = messagesInState(state);

        assertRefusedUnchanged(
                messages,
                () -> messages.claim(messageId(1), ROOM, PhoneConsent.MAY_BE_MESSAGED, SOON),
                new MessageNotClaimable(messageId(1)));
    }

    static Stream<State> notClaimableStates() {
        return Stream.of(State.SENDING, State.ACCEPTED, State.DROPPED);
    }

    static Stream<Arguments> answersForAMessageNotSending() {
        return Stream.of(State.PENDING, State.ACCEPTED, State.UNKNOWN, State.DROPPED)
                .flatMap(state -> Stream.of(
                        Arguments.of(state, "accepted", (Command) m -> m.markAccepted(messageId(1), REFERENCE, SOON)),
                        Arguments.of(state, "refused", (Command) m -> m.dropRefused(messageId(1), SOON)),
                        Arguments.of(state, "outcome unknown", (Command)
                                m -> m.markOutcomeUnknown(messageId(1), ProviderRepeats.NOT_DROPPED, SOON))));
    }

    @ParameterizedTest(name = "{0} message, {1}")
    @MethodSource("answersForAMessageNotSending")
    void GivenAMessageNotSending_WhenAProviderAnswerIsReported_ThenMessageNotSending(
            State state, String name, Command command) {
        StopMessages messages = messagesInState(state);

        assertRefusedUnchanged(messages, () -> command.run(messages), new MessageNotSending(messageId(1)));
    }

    // --- claims (NFR-190, NFR-196, FR-363)

    @Test
    void GivenAMessageExactly15MinutesPastItsTrigger_WhenClaimed_ThenItIsSending() {
        StopMessages messages = messagesInState(State.PENDING);

        assertThat(messages.claim(messageId(1), ROOM, PhoneConsent.MAY_BE_MESSAGED, minutesAfterTen(15)))
                .isEqualTo(Claim.CLAIMED);
        assertThat(stateOf(messages)).isEqualTo(new MessageState.Sending(minutesAfterTen(15)));
    }

    @Test
    void GivenAMessageASecondPast15Minutes_WhenClaimed_ThenItIsDroppedAsStale() {
        StopMessages messages = messagesInState(State.PENDING);
        Instant late = minutesAfterTen(15).plusSeconds(1);

        assertThat(messages.claim(messageId(1), ROOM, PhoneConsent.MAY_BE_MESSAGED, late))
                .isEqualTo(Claim.DROPPED);
        assertThat(stateOf(messages)).isEqualTo(new MessageState.Dropped(late, DropCause.STALE));
    }

    @Test
    void GivenAPhoneThatOptedOutAfterTheTrigger_WhenClaimed_ThenTheMessageIsDropped() {
        StopMessages messages = messagesInState(State.PENDING);

        assertThat(messages.claim(messageId(1), ROOM, PhoneConsent.OPTED_OUT, SOON))
                .isEqualTo(Claim.DROPPED);
        assertThat(stateOf(messages)).isEqualTo(new MessageState.Dropped(SOON, DropCause.OPTED_OUT));
    }

    @Test
    void
            GivenAMessageOfUnknownOutcome_WhenClaimedAfterItsPhoneOptedOut_ThenItIsDroppedWithItsOutcomeUnknownAndStillCounts() {
        StopMessages messages = messagesInState(State.UNKNOWN);

        assertThat(messages.claim(messageId(1), ROOM, PhoneConsent.OPTED_OUT, SOON))
                .isEqualTo(Claim.DROPPED);

        MessageState dropped = stateOf(messages);
        assertThat(dropped).isEqualTo(new MessageState.Dropped(SOON, DropCause.OUTCOME_UNKNOWN));
        List<MessageState> claimedToday = new ArrayList<>(Collections.nCopies(999, ACCEPTED_TODAY));
        claimedToday.add(dropped);
        assertThat(DailySendCap.counting(claimedToday).hasRoom()).isFalse();
    }

    @Test
    void GivenTheDaysCapReached_WhenClaimed_ThenTheMessageWaitsUnchanged() {
        StopMessages messages = messagesInState(State.PENDING);
        List<MessageDescription> before = everyMessageOf(messages);

        assertThat(messages.claim(messageId(1), new DailySendCap(1_000), PhoneConsent.MAY_BE_MESSAGED, SOON))
                .isEqualTo(Claim.WAITING);
        assertThat(everyMessageOf(messages)).isEqualTo(before);
        assertThat(messages.claim(messageId(1), new DailySendCap(999), PhoneConsent.MAY_BE_MESSAGED, SOON))
                .isEqualTo(Claim.CLAIMED);
    }

    // --- dropping stale messages (NFR-190)

    @Test
    void GivenMessagesOfEveryState_WhenStaleOnesAreDropped_ThenEveryUnendedOnePast15MinutesIsDroppedAndCounted() {
        // "Arriving soon" first: after an arrival was sent, its projection would add "time changed".
        StopMessages messages = aStopMessages()
                .with(2, MessageType.ARRIVING_SOON, new MessageState.Unknown(minutesAfterTen(1)))
                .withOutForDelivery(1, new MessageState.Sending(minutesAfterTen(1)))
                .with(3, MessageType.DELIVERY_CHANGED, new MessageState.Pending(TEN))
                .with(4, MessageType.DELIVERED, new MessageState.Accepted(minutesAfterTen(1), REFERENCE))
                .build();
        Instant late = minutesAfterTen(15).plusSeconds(1);

        assertThat(messages.dropStale(minutesAfterTen(15))).isZero();
        assertThat(messages.dropStale(late)).isEqualTo(3);

        assertThat(messages.messages())
                .extracting(OutgoingMessage::id, OutgoingMessage::state)
                .containsExactly(
                        tuple(messageId(2), new MessageState.Dropped(late, DropCause.OUTCOME_UNKNOWN)),
                        tuple(messageId(1), new MessageState.Dropped(late, DropCause.STALE_WHILE_SENDING)),
                        tuple(messageId(3), new MessageState.Dropped(late, DropCause.STALE)),
                        tuple(messageId(4), new MessageState.Accepted(minutesAfterTen(1), REFERENCE)));
    }

    @Test
    void GivenAMessageOfUnknownOutcomeASecondPast15Minutes_WhenClaimed_ThenItIsDroppedWithItsOutcomeUnknown() {
        StopMessages messages = messagesInState(State.UNKNOWN);
        Instant late = minutesAfterTen(15).plusSeconds(1);

        assertThat(messages.claim(messageId(1), ROOM, PhoneConsent.MAY_BE_MESSAGED, late))
                .isEqualTo(Claim.DROPPED);
        assertThat(stateOf(messages)).isEqualTo(new MessageState.Dropped(late, DropCause.OUTCOME_UNKNOWN));
    }

    @Test
    void GivenAMessageDroppedWhilePending_WhenTheProviderReportsItAccepted_ThenMessageNotSending() {
        StopMessages messages = aStopMessages()
                .withOutForDelivery(1, new MessageState.Dropped(minutesAfterTen(16), DropCause.STALE))
                .build();

        assertRefusedUnchanged(
                messages,
                () -> messages.markAccepted(messageId(1), REFERENCE, minutesAfterTen(17)),
                new MessageNotSending(messageId(1)));
    }

    @Test
    void
            GivenADeliveredMessageDroppedAsStaleWhileSending_WhenTheProviderAcceptsIt_ThenItIsAcceptedAndOpensItsRatingRequest() {
        StopMessages messages = aStopMessages()
                .withDeliveredAskingForARating(1, TO_MOBILE, new MessageState.Sending(minutesAfterTen(14)))
                .build();
        messages.dropStale(minutesAfterTen(16));

        assertThat(messages.markAccepted(messageId(1), REFERENCE, minutesAfterTen(17)))
                .contains(new RatingQuestion(STOP, MOBILE, minutesAfterTen(17)));
        assertThat(stateOf(messages)).isEqualTo(new MessageState.Accepted(minutesAfterTen(17), REFERENCE));
        assertThat(stateOf(messages).countsTowardTheDailyCap()).isTrue();
    }

    // --- acceptance and the rating question (DL §6.2)

    @Test
    void GivenADeliveredMessageThatAsksForARating_WhenAccepted_ThenItGivesTheQuestionToOpenARequestFor() {
        StopMessages messages = aStopMessages()
                .withDeliveredAskingForARating(1, TO_MOBILE, new MessageState.Sending(minutesAfterTen(1)))
                .build();

        assertThat(messages.markAccepted(messageId(1), REFERENCE, SOON))
                .contains(new RatingQuestion(STOP, MOBILE, SOON));
    }

    @Test
    void GivenADeliveredMessageToAnotherPhoneThanAnEarlierMessage_WhenAccepted_ThenTheQuestionGoesToItsOwnPhone() {
        StopMessages messages = aStopMessages()
                .withOutForDelivery(1, ACCEPTED_TODAY)
                .withDeliveredAskingForARating(2, TO_OTHER_MOBILE, new MessageState.Sending(minutesAfterTen(1)))
                .build();

        assertThat(messages.markAccepted(messageId(2), REFERENCE, SOON))
                .contains(new RatingQuestion(STOP, OTHER_MOBILE, SOON));
    }

    @Test
    void GivenAnyOtherMessage_WhenAccepted_ThenThereIsNoQuestion() {
        StopMessages messages = messagesInState(State.SENDING);

        assertThat(messages.markAccepted(messageId(1), REFERENCE, SOON)).isEmpty();
    }

    // --- retention (NFR-184, ADR-108)

    @Test
    void GivenMessages_WhenTheirRetentionIsAsked_ThenItEnds90DaysAfterTheLastStateChange() {
        StopMessages messages = aStopMessages()
                .withOutForDelivery(1, new MessageState.Accepted(minutesAfterTen(1), REFERENCE))
                .with(2, MessageType.DELIVERED, new MessageState.Dropped(minutesAfterTen(20), DropCause.STALE))
                .build();

        assertThat(messages.retentionEndsAt()).contains(Instant.parse("2027-09-13T07:20:00Z"));
        assertThat(aStopMessages().build().retentionEndsAt()).isEmpty();
    }
}
