package com.dispatchflow.liveops.domain;

import static com.dispatchflow.shared.AsSaved.saveInMemory;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.liveops.domain.delivery.Delivery;
import com.dispatchflow.liveops.domain.delivery.DeliveryDescription;
import com.dispatchflow.liveops.domain.delivery.Entitlement;
import com.dispatchflow.liveops.domain.delivery.HoldCheck;
import com.dispatchflow.liveops.domain.delivery.LaterAttempt;
import com.dispatchflow.liveops.domain.delivery.LeaveAtDoor;
import com.dispatchflow.liveops.domain.delivery.StopWhereabouts;
import com.dispatchflow.liveops.domain.outcome.CorrectionReason;
import com.dispatchflow.liveops.domain.outcome.DispatcherOutcome;
import com.dispatchflow.liveops.domain.outcome.FailureReason;
import com.dispatchflow.liveops.domain.outcome.FailureReasonKind;
import com.dispatchflow.liveops.domain.proof.Proof;
import com.dispatchflow.liveops.domain.proof.ProofId;
import com.dispatchflow.liveops.domain.proof.ProofKind;
import com.dispatchflow.liveops.domain.proof.ProofNote;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.DomainAssertions;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.DomainEvent;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/**
 * Shared test data for Live Operations: fixed IDs, instants on Monday 1 March 2027 (Israel time is
 * UTC+2 then), other values the domain tests share, and a builder of deliveries. The builder
 * reaches each state through the delivery's own commands, so every state is one the
 * commands reach (ADR-127 decision 1), and saves each but {@code fresh()} with {@code AsSaved}.
 */
public final class LiveOpsFixtures {

    /** The stop the tests report on. */
    public static final StopId STOP = StopId.of(uuid(1));
    /** The order's stop after a put-back. */
    public static final StopId LATER_STOP = StopId.of(uuid(2));
    /** The order of both stops. */
    public static final OrderId ORDER = OrderId.of(uuid(3));
    /** The order's first attempt. */
    public static final Attempt FIRST = Attempt.of(1);
    /** The order's second attempt, as after a put-back. */
    public static final Attempt SECOND = Attempt.of(2);
    /** The driver of {@link #ROUTE_A}. */
    public static final AccountId DRIVER_A = AccountId.of(uuid(10));
    /** The driver of {@link #ROUTE_B}. */
    public static final AccountId DRIVER_B = AccountId.of(uuid(11));
    /** The driver of {@link #ROUTE_C}. */
    public static final AccountId DRIVER_C = AccountId.of(uuid(13));
    /** The dispatcher who decides, records and corrects. */
    public static final AccountId DISPATCHER = AccountId.of(uuid(12));
    /** The route {@link #DRIVER_A} drives. */
    public static final RouteId ROUTE_A = RouteId.of(uuid(20));
    /** The route {@link #DRIVER_B} drives. */
    public static final RouteId ROUTE_B = RouteId.of(uuid(21));
    /** The route {@link #DRIVER_C} drives. */
    public static final RouteId ROUTE_C = RouteId.of(uuid(22));
    /** The plan of the routes. */
    public static final PlanId PLAN = PlanId.of(uuid(30));
    /** The first held report's ID. */
    public static final HeldReportId HELD_1 = HeldReportId.of(uuid(40));
    /** The second held report's ID. */
    public static final HeldReportId HELD_2 = HeldReportId.of(uuid(41));
    /** The third held report's ID. */
    public static final HeldReportId HELD_3 = HeldReportId.of(uuid(42));
    /** The uploaded file of {@link #SIGNATURE}. */
    public static final ProofId SIGNATURE_FILE = ProofId.of(uuid(50));

    static final ProofId PHOTO_FILE = ProofId.of(uuid(51));
    /** The plan's first revision. */
    public static final RevisionNo REV_1 = RevisionNo.of(1);
    /** The plan's second revision. */
    public static final RevisionNo REV_2 = RevisionNo.of(2);
    /** The delivery date, 1 March 2027. */
    public static final DeliveryDate DATE = DeliveryDate.of(LocalDate.of(2027, 3, 1));

    /** 08:00 UTC (10:00 local): when the late cases' report was made. */
    public static final Instant T_0800 = Instant.parse("2027-03-01T08:00:00Z");

    /** 09:00 UTC, inside the contact window of {@link #LATE}. */
    public static final Instant T_0900 = Instant.parse("2027-03-01T09:00:00Z");
    /** 10:00 UTC: the server's time when the tests record. */
    public static final Instant NOW = Instant.parse("2027-03-01T10:00:00Z");
    /** 10:30 UTC, for a step after {@link #NOW}. */
    public static final Instant LATER = Instant.parse("2027-03-01T10:30:00Z");

    /** Sent online: corrected time 08:00 UTC, received at once, so no contact window. */
    public static final CorrectedTime ONLINE = CorrectedTime.of(T_0800, T_0800, T_0800);

    /** Made offline at 08:00 and received at 10:00 (UTC): window 08:02 to 09:58. */
    public static final CorrectedTime LATE = CorrectedTime.of(T_0800, NOW, NOW);

    /** A signature proof with no note. */
    public static final Proof SIGNATURE = Proof.of(ProofKind.SIGNATURE, SIGNATURE_FILE, Optional.empty());
    /** A photo proof with a note. */
    public static final Proof PHOTO = Proof.of(ProofKind.PHOTO, PHOTO_FILE, ProofNote.of("by the blue door"));
    /** The failure reason: the customer was absent. */
    public static final FailureReason ABSENT = FailureReason.of(FailureReasonKind.CUSTOMER_ABSENT);
    /** Driver A's route held the stop in revision 1, with A driving it. */
    public static final Entitlement ON_ROUTE = new Entitlement.OnRoute(REV_1, DRIVER_A, DRIVER_A);

    /** As {@link #ON_ROUTE}, for driver B's route. */
    public static final Entitlement ON_ROUTE_B = new Entitlement.OnRoute(REV_1, DRIVER_B, DRIVER_B);
    /** As {@link #ON_ROUTE}, for driver C's route. */
    public static final Entitlement ON_ROUTE_C = new Entitlement.OnRoute(REV_1, DRIVER_C, DRIVER_C);
    /** The report's route did not hold the stop. */
    public static final Entitlement NOT_ON_ROUTE = new Entitlement.NotOnRoute();
    /** The stop is still on the report's route. */
    public static final StopWhereabouts SERVING = new StopWhereabouts.OnServingRoute();
    /** The stop is now on driver B's route. */
    public static final StopWhereabouts ON_B = new StopWhereabouts.OnAnotherRoute(ROUTE_B);
    /** The stop has not moved, and the account made no contact. */
    public static final HoldCheck NO_HOLD = HoldCheck.of(SERVING, List.of());
    /** The stop moved to B's route; a contact at 09:00 UTC. */
    public static final HoldCheck MOVED_WITH_CONTACT = HoldCheck.of(ON_B, List.of(T_0900));
    /** The stop moved to A's route; a contact at 09:00 UTC. */
    public static final HoldCheck MOVED_TO_A_WITH_CONTACT =
            HoldCheck.of(new StopWhereabouts.OnAnotherRoute(ROUTE_A), List.of(T_0900));
    /** Why a dispatcher corrects: the driver tapped the wrong button. */
    public static final CorrectionReason TYPO = CorrectionReason.of("driver tapped the wrong button");

    private LiveOpsFixtures() {}

    /** Returns a fixed version 7 UUID that ends in {@code n}, padded to 12 digits. */
    public static UUID uuid(int n) {
        return UUID.fromString(String.format("0190a5e2-0000-7000-a000-%012d", n));
    }

    /** Returns driver A's report for A's route, made at {@code time}. */
    public static DriverReport reportByA(CorrectedTime time) {
        return new DriverReport(DRIVER_A, ROUTE_A, time);
    }

    /** Returns driver B's report for B's route, made at {@code time}. */
    public static DriverReport reportByB(CorrectedTime time) {
        return new DriverReport(DRIVER_B, ROUTE_B, time);
    }

    /** Returns driver C's report for C's route, made at {@code time}. */
    public static DriverReport reportByC(CorrectedTime time) {
        return new DriverReport(DRIVER_C, ROUTE_C, time);
    }

    /** Asserts a refusal, and that it changed neither the state nor the pending events. */
    public static void assertRefusedUnchanged(Delivery delivery, ThrowingCallable call, DomainError expected) {
        DeliveryDescription before = DeliveryDescription.of(delivery);
        List<DomainEvent> events = delivery.pendingEvents();

        DomainAssertions.assertRefused(call, expected);

        assertThat(DeliveryDescription.of(delivery)).isEqualTo(before);
        assertThat(delivery.pendingEvents()).isEqualTo(events);
    }

    /** Returns a builder of deliveries. */
    public static DeliveryBuilder aDelivery() {
        return new DeliveryBuilder();
    }

    /**
     * Builds a delivery in each state of DL §9.3 through its commands, and saves it;
     * {@code fresh()} gives one never saved.
     */
    public static final class DeliveryBuilder {

        private DeliveryBuilder() {}

        /** Creates a delivery with no fact, not saved. */
        public Delivery fresh() {
            return Delivery.createEmpty(STOP, ORDER, FIRST);
        }

        /** Builds a saved delivery with driver A's arrival. */
        public Delivery arrived() {
            Delivery delivery = fresh();
            delivery.recordArrival(reportByA(ONLINE), ON_ROUTE, SERVING);
            return saveInMemory(delivery);
        }

        /** Builds a saved delivery A reported delivered, with a signature. */
        public Delivery delivered() {
            Delivery delivery = fresh();
            delivery.recordOrHoldDelivered(
                    reportByA(ONLINE),
                    Optional.of(SIGNATURE),
                    false,
                    LeaveAtDoor.NOT_ALLOWED,
                    ON_ROUTE,
                    NO_HOLD,
                    HELD_1,
                    NOW);
            return saveInMemory(delivery);
        }

        /** Builds a saved delivery A reported failed: the customer was absent. */
        public Delivery failed() {
            Delivery delivery = fresh();
            delivery.recordOrHoldFailed(reportByA(ONLINE), ABSENT, ON_ROUTE, NO_HOLD, HELD_1, NOW);
            return saveInMemory(delivery);
        }

        /**
         * Driver B's late *delivered* for a stop now on A's route, held as {@link #HELD_1}; A's own
         * reports are then on the stop's current route.
         */
        public Delivery held() {
            Delivery delivery = fresh();
            holdLateReport(delivery, HELD_1);
            return saveInMemory(delivery);
        }

        /** Builds a saved delivery with A's arrival, then B's late report held. */
        public Delivery heldAfterArrival() {
            Delivery delivery = fresh();
            delivery.recordArrival(reportByA(ONLINE), ON_ROUTE, SERVING);
            holdLateReport(delivery, HELD_1);
            return saveInMemory(delivery);
        }

        /** Held, then refused by a dispatcher: pending, with the refused report on record. */
        public Delivery pendingAfterRefusal() {
            Delivery delivery = held();
            delivery.refuseHeldReport(HELD_1, DISPATCHER, NOW);
            return saveInMemory(delivery);
        }

        /** Builds a saved failed delivery a dispatcher corrected to delivered. */
        public Delivery failedThenCorrected() {
            Delivery delivery = failed();
            delivery.correct(
                    new DispatcherOutcome.Delivered(false),
                    TYPO,
                    Optional.empty(),
                    DISPATCHER,
                    new LaterAttempt.None(),
                    LeaveAtDoor.NOT_ALLOWED,
                    NOW);
            return saveInMemory(delivery);
        }

        static void holdLateReport(Delivery delivery, HeldReportId id) {
            delivery.recordOrHoldDelivered(
                    reportByB(LATE),
                    Optional.of(SIGNATURE),
                    false,
                    LeaveAtDoor.NOT_ALLOWED,
                    ON_ROUTE_B,
                    MOVED_TO_A_WITH_CONTACT,
                    id,
                    NOW);
        }
    }
}
