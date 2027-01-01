package com.dispatchflow.liveops.domain.delivery;

import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ABSENT;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.DISPATCHER;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.DRIVER_A;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.DRIVER_B;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.DRIVER_C;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.HELD_1;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.HELD_2;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.HELD_3;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.LATE;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.LATER;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.MOVED_WITH_CONTACT;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.NOW;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.NO_HOLD;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ONLINE;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ON_B;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ON_ROUTE;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ON_ROUTE_C;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ORDER;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.PHOTO;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.REV_1;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ROUTE_A;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.ROUTE_C;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.SERVING;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.SIGNATURE;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.STOP;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.T_0800;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.aDelivery;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.reportByA;
import static com.dispatchflow.liveops.domain.LiveOpsFixtures.reportByC;
import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.dispatchflow.liveops.domain.CancellationKind;
import com.dispatchflow.liveops.domain.DriverReport;
import com.dispatchflow.liveops.domain.LiveOpsFixtures;
import com.dispatchflow.liveops.domain.outcome.DispatcherOutcome;
import com.dispatchflow.liveops.domain.outcome.FailureReason;
import com.dispatchflow.liveops.domain.outcome.HeldReport;
import com.dispatchflow.liveops.domain.outcome.HeldState;
import com.dispatchflow.liveops.domain.outcome.Origin;
import com.dispatchflow.liveops.domain.outcome.Outcome;
import com.dispatchflow.liveops.events.OutcomeKind;
import com.dispatchflow.liveops.events.OutcomeRecorded;
import com.dispatchflow.shared.EventId;
import com.dispatchflow.shared.Version;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * How a driver's reports and a dispatcher's records become a stop's facts (DL §8, §9.3): the event
 * an outcome raises, the hold of BR-132 at its window's edges, BR-136's further hold, an outcome on
 * the current route overtaking held reports (BR-134), confirming and refusing (BR-135), and
 * *served after cancellation* (BR-130).
 */
class DeliveryReportsTest {

    private static final HoldCheck NOW_ON_A_NO_CONTACT =
            HoldCheck.of(new StopWhereabouts.OnAnotherRoute(ROUTE_A), List.of());

    /** Route A held the stop in revision 1, with A driving it; it is B's route now. */
    private static final Entitlement HANDED_FROM_A_TO_B = new Entitlement.OnRoute(REV_1, DRIVER_A, DRIVER_B);

    /** Route A held the stop in revision 2, once it was handed to B, and B drives it now. */
    private static final Entitlement DRIVEN_BY_B = new Entitlement.OnRoute(LiveOpsFixtures.REV_2, DRIVER_B, DRIVER_B);

    @Test
    void GivenANewStop_WhenADriverDelivers_ThenOutcomeRecordedNamesTheStopRouteAndCorrectedTime() {
        Delivery delivery = aDelivery().fresh();

        ReportAnswer answer = delivery.recordOrHoldDelivered(
                reportByA(ONLINE),
                Optional.of(SIGNATURE),
                false,
                LeaveAtDoor.NOT_ALLOWED,
                ON_ROUTE,
                NO_HOLD,
                HELD_1,
                NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of()));
        assertThat(delivery.pendingEvents())
                .containsExactly(new OutcomeRecorded(
                        new EventId("OutcomeRecorded", STOP.value(), Version.of(0), 0),
                        NOW,
                        STOP,
                        ORDER,
                        1,
                        ROUTE_A,
                        OutcomeKind.DELIVERED,
                        false,
                        T_0800,
                        false,
                        DRIVER_A));
        assertThat(delivery.outcomeTime()).contains(T_0800);
        assertThat(delivery.effectiveOutcome()).contains(Outcome.Delivered.withProof(SIGNATURE, false));
    }

    @Test
    void GivenALeaveAtDoorOrder_WhenADriverLeavesItWithAPhoto_ThenItIsRecordedAndAnnouncedAsLeftAtTheDoor() {
        Delivery delivery = aDelivery().fresh();

        delivery.recordOrHoldDelivered(
                reportByA(ONLINE), Optional.of(PHOTO), true, LeaveAtDoor.ALLOWED, ON_ROUTE, NO_HOLD, HELD_1, NOW);

        assertThat(delivery.effectiveOutcome()).contains(Outcome.Delivered.withProof(PHOTO, true));
        assertThat(delivery.pendingEvents())
                .singleElement()
                .isInstanceOfSatisfying(
                        OutcomeRecorded.class,
                        recorded -> assertThat(recorded.leftAtDoor()).isTrue());
    }

    @Test
    void GivenALeftAtTheDoorStop_WhenCorrectedToFailed_ThenTheFirstOutcomesEventStillSaysLeftAtTheDoor() {
        Delivery delivery = aDelivery().fresh();
        delivery.recordOrHoldDelivered(
                reportByA(ONLINE), Optional.of(PHOTO), true, LeaveAtDoor.ALLOWED, ON_ROUTE, NO_HOLD, HELD_1, NOW);
        assertThat(delivery.pendingEvents())
                .singleElement()
                .isInstanceOfSatisfying(
                        OutcomeRecorded.class,
                        recorded -> assertThat(recorded.leftAtDoor()).isTrue());
        Delivery reloaded = saveInMemory(delivery);

        reloaded.correct(
                new DispatcherOutcome.Failed(ABSENT),
                LiveOpsFixtures.TYPO,
                Optional.empty(),
                DISPATCHER,
                new LaterAttempt.None(),
                LeaveAtDoor.ALLOWED,
                LATER);

        assertThat(reloaded.effectiveOutcome()).contains(new Outcome.Failed(ABSENT));
        assertThat(reloaded.pendingEvents()).isEmpty();
    }

    @Test
    void GivenAnArrivalAndThenAHeldReport_WhenAskedWhetherItHasAnArrival_ThenItHasThoughItsStateIsHeld() {
        Delivery delivery = aDelivery().heldAfterArrival();

        assertThat(delivery.status()).isEqualTo(DeliveryStatus.HELD);
        assertThat(delivery.hasArrival()).isTrue();
        assertThat(aDelivery().arrived().hasArrival()).isTrue();
        assertThat(aDelivery().held().hasArrival()).isFalse();
        assertThat(aDelivery().delivered().hasArrival()).isFalse();
    }

    @Test
    void GivenANewStop_WhenADispatcherRecordsOnBehalf_ThenItNeedsNoProofAndCountsFromNow() {
        Delivery delivery = aDelivery().fresh();

        delivery.recordOnBehalf(DISPATCHER, ROUTE_A, new DispatcherOutcome.Delivered(true), LeaveAtDoor.ALLOWED, NOW);

        assertThat(delivery.pendingEvents())
                .containsExactly(new OutcomeRecorded(
                        new EventId("OutcomeRecorded", STOP.value(), Version.of(0), 0),
                        NOW,
                        STOP,
                        ORDER,
                        1,
                        ROUTE_A,
                        OutcomeKind.DELIVERED,
                        true,
                        NOW,
                        true,
                        DISPATCHER));
        assertThat(delivery.outcomes().get(0).origin()).isEqualTo(new Origin.OnBehalf(ROUTE_A));
    }

    @Test
    void GivenALateReportForAStopNowOnAnotherRoute_WhenTheAccountWasInContact_ThenItIsHeldAndRaisesNothing() {
        Delivery delivery = aDelivery().fresh();

        ReportAnswer answer = delivery.recordOrHoldDelivered(
                reportByA(LATE),
                Optional.of(SIGNATURE),
                false,
                LeaveAtDoor.NOT_ALLOWED,
                ON_ROUTE,
                MOVED_WITH_CONTACT,
                HELD_1,
                NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Held(HELD_1));
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.HELD);
        assertThat(delivery.effectiveOutcome()).isEmpty();
        assertThat(delivery.pendingEvents()).isEmpty();
    }

    @ParameterizedTest(name = "contact at {0}: held {1}")
    @CsvSource({
        "2027-03-01T08:01:59Z, false",
        "2027-03-01T08:02:00Z, true",
        "2027-03-01T08:02:01Z, true",
        "2027-03-01T09:57:59Z, true",
        "2027-03-01T09:58:00Z, true",
        "2027-03-01T09:58:01Z, false"
    })
    void GivenAContactNearTheWindowsEdges_WhenALateReportArrives_ThenBothEndsCount(String contact, boolean held) {
        Delivery delivery = aDelivery().fresh();
        HoldCheck check = HoldCheck.of(ON_B, List.of(Instant.parse(contact)));

        ReportAnswer answer = delivery.recordOrHoldFailed(reportByA(LATE), ABSENT, ON_ROUTE, check, HELD_1, NOW);

        assertThat(answer instanceof ReportAnswer.Held).isEqualTo(held);
    }

    @Test
    void GivenALateReportBeforeACancellation_WhenNotHeld_ThenItIsServedAfterCancellation() {
        Delivery delivery = aDelivery().fresh();
        StopWhereabouts cancelled = new StopWhereabouts.Cancelled(
                CancellationKind.ORDER_RESCHEDULED, Instant.parse("2027-03-01T09:00:00Z"));

        delivery.recordOrHoldFailed(reportByA(LATE), ABSENT, ON_ROUTE, HoldCheck.of(cancelled, List.of()), HELD_1, NOW);

        assertThat(delivery.outcomes().get(0).origin())
                .isEqualTo(new Origin.Reported(ROUTE_A, REV_1, LATE, Optional.of(CancellationKind.ORDER_RESCHEDULED)));
    }

    @Test
    void GivenALateReportBeforeACancellation_WhenTheAccountWasInContact_ThenItIsHeldAsOverridingIt() {
        Delivery delivery = aDelivery().fresh();
        StopWhereabouts cancelled =
                new StopWhereabouts.Cancelled(CancellationKind.PLAN_CANCELLED, Instant.parse("2027-03-01T09:30:00Z"));

        ReportAnswer answer = delivery.recordOrHoldFailed(
                reportByA(LATE),
                ABSENT,
                ON_ROUTE,
                HoldCheck.of(cancelled, List.of(Instant.parse("2027-03-01T09:00:00Z"))),
                HELD_1,
                NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Held(HELD_1));
        assertThat(delivery.heldReports().get(0).overriddenCancellation()).contains(CancellationKind.PLAN_CANCELLED);
    }

    @Test
    void GivenADroppedStop_WhenALateReportArrivesWithContact_ThenItIsRecordedNotHeld() {
        Delivery delivery = aDelivery().fresh();

        ReportAnswer answer = delivery.recordOrHoldFailed(
                reportByA(LATE),
                ABSENT,
                ON_ROUTE,
                HoldCheck.of(new StopWhereabouts.Dropped(), List.of(Instant.parse("2027-03-01T09:00:00Z"))),
                HELD_1,
                NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of()));
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.FAILED);
    }

    @Test
    void GivenAnotherDriversHeldReport_WhenAFurtherLateReportArrivesWithNoContact_ThenItIsHeldToo() {
        Delivery delivery = aDelivery().held();

        ReportAnswer answer =
                delivery.recordOrHoldFailed(reportByC(LATE), ABSENT, ON_ROUTE_C, NOW_ON_A_NO_CONTACT, HELD_2, NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Held(HELD_2));
        assertThat(delivery.heldReports()).extracting(HeldReport::id).containsExactly(HELD_1, HELD_2);
    }

    @Test
    void GivenTwoHeldReports_WhenTheStopsCurrentDriverDelivers_ThenBothAreOvertakenAndTheOutcomeStands() {
        Delivery delivery = aDelivery().held();
        DeliveryReportsTest.holdAnotherReport(delivery);
        Delivery reloaded = saveInMemory(delivery);

        ReportAnswer answer = reloaded.recordOrHoldDelivered(
                reportByA(ONLINE),
                Optional.of(SIGNATURE),
                false,
                LeaveAtDoor.NOT_ALLOWED,
                ON_ROUTE,
                NO_HOLD,
                HELD_3,
                LATER);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of(HELD_1, HELD_2)));
        assertThat(reloaded.heldReports())
                .extracting(HeldReport::state)
                .containsExactly(new HeldState.Overtaken(LATER), new HeldState.Overtaken(LATER));
        assertThat(reloaded.status()).isEqualTo(DeliveryStatus.DELIVERED);
    }

    @Test
    void GivenTwoHeldReports_WhenOneIsConfirmed_ThenItIsTheOutcomeAndTheOtherIsOvertaken() {
        Delivery delivery = aDelivery().held();
        DeliveryReportsTest.holdAnotherReport(delivery);
        Delivery reloaded = saveInMemory(delivery);

        ReportAnswer answer = reloaded.confirmHeldReport(HELD_2, DISPATCHER, LATER);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of(HELD_1)));
        assertThat(reloaded.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(reloaded.outcomeTime()).contains(T_0800);
        assertThat(reloaded.heldReports())
                .extracting(HeldReport::state)
                .containsExactly(new HeldState.Overtaken(LATER), new HeldState.Confirmed(DISPATCHER, LATER));
        assertThat(reloaded.pendingEvents())
                .containsExactly(new OutcomeRecorded(
                        new EventId("OutcomeRecorded", STOP.value(), Version.of(2), 0),
                        LATER,
                        STOP,
                        ORDER,
                        1,
                        ROUTE_C,
                        OutcomeKind.FAILED,
                        false,
                        T_0800,
                        false,
                        DRIVER_C));
    }

    @Test
    void GivenTwoHeldReports_WhenOneIsRefused_ThenTheStopStaysHeld() {
        Delivery delivery = aDelivery().held();
        DeliveryReportsTest.holdAnotherReport(delivery);
        Delivery reloaded = saveInMemory(delivery);

        reloaded.refuseHeldReport(HELD_1, DISPATCHER, LATER);

        assertThat(reloaded.status()).isEqualTo(DeliveryStatus.HELD);
        assertThat(reloaded.heldReports().get(0).state())
                .isEqualTo(new HeldState.RefusedByDispatcher(DISPATCHER, LATER));
        assertThat(reloaded.pendingEvents()).isEmpty();
    }

    @Test
    void GivenAHeldReport_WhenTheCurrentRoutesDriverArrives_ThenTheArrivalIsKeptAndTheStopStaysHeld() {
        Delivery delivery = aDelivery().held();

        delivery.recordArrival(reportByA(ONLINE), ON_ROUTE, SERVING);

        assertThat(delivery.status()).isEqualTo(DeliveryStatus.HELD);
        assertThat(delivery.arrivedAt()).contains(T_0800);
        assertThat(delivery.arrival().orElseThrow().driver()).isEqualTo(DRIVER_A);
    }

    @Test
    void GivenAHeldReport_WhenADispatcherRecordsOnBehalf_ThenTheHeldReportIsOvertaken() {
        Delivery delivery = aDelivery().held();

        ReportAnswer answer = delivery.recordOnBehalf(
                DISPATCHER, ROUTE_A, new DispatcherOutcome.Failed(ABSENT), LeaveAtDoor.NOT_ALLOWED, LATER);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of(HELD_1)));
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.FAILED);
    }

    // --- a driver the route was handed away from (BR-02, BR-132, ADR-114)

    @Test
    void GivenARouteHandedFromAToB_WhenAsDeliveredTimedBeforeTheHandOverArrives_ThenItIsHeldEvenWithNoContact() {
        Delivery delivery = aDelivery().fresh();

        ReportAnswer answer = delivery.recordOrHoldDelivered(
                reportByA(LATE),
                Optional.of(SIGNATURE),
                false,
                LeaveAtDoor.NOT_ALLOWED,
                HANDED_FROM_A_TO_B,
                NO_HOLD,
                HELD_1,
                NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Held(HELD_1));
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.HELD);
        assertThat(delivery.heldReports())
                .extracting(HeldReport::driver, HeldReport::route)
                .containsExactly(tuple(DRIVER_A, ROUTE_A));
        assertThat(delivery.pendingEvents()).isEmpty();
    }

    @Test
    void GivenARouteHandedFromAToB_WhenAsFailedSentOnlineArrives_ThenItIsHeldNotRecorded() {
        Delivery delivery = aDelivery().fresh();

        ReportAnswer answer =
                delivery.recordOrHoldFailed(reportByA(ONLINE), ABSENT, HANDED_FROM_A_TO_B, NO_HOLD, HELD_1, NOW);

        assertThat(answer).isEqualTo(new ReportAnswer.Held(HELD_1));
        assertThat(delivery.effectiveOutcome()).isEmpty();
        assertThat(delivery.pendingEvents()).isEmpty();
    }

    @Test
    void GivenAsReportHeldAfterTheHandOver_WhenBDeliversOnTheRoute_ThenBsOutcomeOvertakesIt() {
        Delivery delivery = aDelivery().fresh();
        delivery.recordOrHoldFailed(reportByA(LATE), ABSENT, HANDED_FROM_A_TO_B, NO_HOLD, HELD_1, NOW);
        Delivery reloaded = saveInMemory(delivery);

        ReportAnswer answer = reloaded.recordOrHoldDelivered(
                new DriverReport(DRIVER_B, ROUTE_A, LiveOpsFixtures.ONLINE),
                Optional.of(SIGNATURE),
                false,
                LeaveAtDoor.NOT_ALLOWED,
                DRIVEN_BY_B,
                NO_HOLD,
                HELD_2,
                LATER);

        assertThat(answer).isEqualTo(new ReportAnswer.Recorded(List.of(HELD_1)));
        assertThat(reloaded.status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(reloaded.outcomes().get(0).by()).isEqualTo(DRIVER_B);
    }

    @Test
    void GivenAsReportHeldAfterTheHandOver_WhenTheDispatcherConfirmsIt_ThenItIsTheOutcome() {
        Delivery delivery = aDelivery().fresh();
        delivery.recordOrHoldFailed(reportByA(LATE), ABSENT, HANDED_FROM_A_TO_B, NO_HOLD, HELD_1, NOW);
        Delivery reloaded = saveInMemory(delivery);

        reloaded.confirmHeldReport(HELD_1, DISPATCHER, LATER);

        assertThat(reloaded.status()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(reloaded.outcomes().get(0).by()).isEqualTo(DRIVER_A);
    }

    @Test
    void GivenADeliveryWithEveryKindOfRecord_WhenPrinted_ThenNoReasonOrNoteAppears() {
        Delivery delivery = aDelivery().fresh();
        delivery.recordOrHoldFailed(
                reportByA(ONLINE), FailureReason.other("neighbour said moved away"), ON_ROUTE, NO_HOLD, HELD_1, NOW);

        assertThat(delivery.toString()).doesNotContain("neighbour");
        assertThat(delivery.outcomes().toString()).doesNotContain("neighbour");
    }

    /** Driver C's late *failed*, held as HELD_2 beside B's because a report is already held (BR-136). */
    private static void holdAnotherReport(Delivery delivery) {
        delivery.recordOrHoldFailed(reportByC(LATE), ABSENT, ON_ROUTE_C, NOW_ON_A_NO_CONTACT, HELD_2, NOW);
    }

    @Test
    void GivenTheProofPhotosNote_WhenPrinted_ThenItIsHidden() {
        assertThat(PHOTO.toString()).doesNotContain("blue door");
    }
}
