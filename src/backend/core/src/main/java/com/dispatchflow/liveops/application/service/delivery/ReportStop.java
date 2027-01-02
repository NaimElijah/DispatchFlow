package com.dispatchflow.liveops.application.service.delivery;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.SessionContacts;
import com.dispatchflow.liveops.application.port.out.AlertRepository;
import com.dispatchflow.liveops.application.port.out.IdempotencyKey;
import com.dispatchflow.liveops.application.port.out.LiveUpdates;
import com.dispatchflow.liveops.application.port.out.PushNotifier;
import com.dispatchflow.liveops.application.port.out.RequestDigest;
import com.dispatchflow.liveops.application.port.out.proof.ProofStore;
import com.dispatchflow.liveops.application.service.DeviceClock;
import com.dispatchflow.liveops.application.service.IdempotencyKeyReused;
import com.dispatchflow.orders.application.api.StopOrders;
import com.dispatchflow.planning.application.api.PublishedRoutes;
import com.dispatchflow.planning.application.api.RouteMembership;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;

/**
 * Takes a driver's report on a stop: arrived, delivered or failed (DL §6.2, §8, ADR-087). The
 * phone's outbox sends each report with a request key, so a retry gets the stored answer (BR-28,
 * NFR-65). A key reused for another request is refused (NFR-130).
 *
 * <p>For a <em>delivered</em> report, {@link ProofStore#find} first reads from disk, before the
 * transaction, what the store knows of the proof the report names. {@link ReportStopChange#apply}
 * takes that answer.
 *
 * <p>{@link ReportStopChange#apply} holds the transaction. It first reads (TS §6.2):
 *
 * <ul>
 *   <li>the report's {@code CorrectedTime}, from the {@link DeviceClock} and the server's clock
 *       (BR-44, BR-110, BR-114);
 *   <li>Planning's {@link RouteMembership#getMembershipAt}, for the stop, the report's route and
 *       that corrected time. Its {@code EntitlementFact} becomes the domain's {@code Entitlement},
 *       and its {@code WhereaboutsFact} becomes the domain's {@code StopWhereabouts};
 *   <li>Access's {@link SessionContacts#listContactTimes}, for the reporting account over the
 *       corrected time's {@code ContactWindow}. Those times join the whereabouts in a {@code
 *       HoldCheck} (DL §8, BR-132, BR-133, ADR-114);
 *   <li>Customers &amp; Orders' {@link StopOrders}, for that one order's door flag, as a {@code
 *       LeaveAtDoor} (FR-366).
 * </ul>
 *
 * <p>Then it changes the stop's {@code Delivery} through {@code recordArrival}, {@code
 * recordOrHoldDelivered} or {@code recordOrHoldFailed}. The stop's first fact creates the {@code
 * Delivery} with {@code Delivery.createEmpty}. Its order and attempt come from the membership's
 * {@code EntitlementFact.OnRoute}, the revision in force at the corrected time, so a late report on
 * a stop the plan has since taken off still creates it (BR-110).
 *
 * <p>The same {@code MembershipFact} gives the stop's plan and the plan's date, which each alert is
 * stored with. Planning answers both from the stored revisions, so an alert on a plan cancelled
 * since has both (FR-336).
 *
 * <p>The same transaction also stores:
 *
 * <ul>
 *   <li>the route's {@code RouteRun}, on the route's first report (FR-327), unless the report is
 *       held or the route was handed away from its sender (ADR-114). The run is stored with its
 *       route's date from Planning's {@link PublishedRoutes};
 *   <li>the dispatcher's alerts for a held report, for a recorded <em>failed</em> (FR-102) and for
 *       each held report the new one overtook (BR-134);
 *   <li>the receipt and the audit record.
 * </ul>
 *
 * <p>A report that BR-90 refuses raises the dispatcher's <em>report refused</em> alert: one that
 * contradicts the stop's outcome or its sender's own held report, or one timed at or after a
 * cancellation or a move to another date. After the refusal, and before it rethrows it, the use
 * case calls {@link ReportStopChange#raiseReportRefusedAlert}, which has a transaction of its own.
 * A repeat of what is already recorded is refused and raises none (BR-88, ADR-107).
 *
 * <p>After the commit, the use case tells the screens through {@link LiveUpdates}. For each alert
 * raised it also calls {@link PushNotifier#alertStaff}, so a staff phone app in the background
 * learns of it (FR-405, ADR-083).
 *
 * <p>Like every changing call it writes its audit record, a refused attempt's in its own
 * transaction (NFR-23, ADR-110). A stale version's refusal is the exception: the web layer's call
 * wrapper records it instead (ADR-140).
 *
 * <p>The proof a <em>delivered</em> report names must be stored, uploaded by the acting driver, and
 * of the kind the report states (FR-367, FR-368, BR-02). A proof that fails any of the three is
 * refused as {@code ProofHasNoFile}, which says only that the report names no file of the driver's
 * own, so the driver learns nothing of another driver's upload. The domain has no error of its own
 * for the uploader or the kind, so the use case raises that one.
 *
 * <p>To Be Implemented. The request key, the hold, photos and the alerts through {@link
 * AlertRepository} are built after online reports with a signature as the proof, and the push
 * through {@link PushNotifier} after them. Rows: FR-29, FR-30, FR-70, FR-102, FR-242, FR-245 to
 * FR-248, FR-298, FR-365 to FR-368, FR-405, BR-02, BR-27, BR-28, BR-88 to BR-90, BR-110, BR-114,
 * BR-132 to BR-136, NFR-65, NFR-130.
 */
public final class ReportStop {

    private final ProofStore proofs;
    private final PushNotifier pushNotifier;
    private final LiveUpdates liveUpdates;
    private final ReportStopChange change;

    /**
     * Creates the use case.
     *
     * @param proofs where uploaded proofs are kept, to check a proof names the driver's own
     *     uploaded file of the stated kind
     * @param pushNotifier the staff's phones, told of each alert raised
     * @param liveUpdates the open screens
     * @param change the use case's transactions
     */
    public ReportStop(ProofStore proofs, PushNotifier pushNotifier, LiveUpdates liveUpdates, ReportStopChange change) {
        this.proofs = proofs;
        this.pushNotifier = pushNotifier;
        this.liveUpdates = liveUpdates;
        this.change = change;
    }

    /**
     * Takes a driver's report. The acting driver is the report's sender; a driver reports only a
     * stop that was on their route at the report's corrected time (BR-02, BR-110).
     *
     * <p>To Be Implemented.
     *
     * @param actor the reporting driver
     * @param report what the driver reports, at which stop of which route
     * @param time the device's time of the report and its clock when it sent it
     * @param key the request key, the outbox row's ID
     * @param digest the request's hash
     * @return what the report did, and whether it is a retry's stored answer
     * @throws com.dispatchflow.shared.RuleViolation with Live Operations' {@code
     *     DeviceTimeOutOfRange} for a device instant outside the years 1 to 9999; for an arrival,
     *     {@code ReportAfterCancellation}, {@code StopNotOnYourRoute}, {@code ArrivalAfterOutcome}
     *     or {@code ArrivalAlreadyRecorded}; for a delivered, {@code ProofRequired}, {@code
     *     ProofHasNoFile} (also for a proof another driver uploaded, or of another kind than
     *     stated), {@code NotALeaveAtDoorOrder}, {@code LeftAtDoorNeedsPhoto}, {@code
     *     ReportAfterCancellation}, {@code StopNotOnYourRoute}, {@code SameOutcomeAlreadyRecorded}
     *     or {@code OutcomeAlreadyRecorded}; for a failed, {@code ReportAfterCancellation}, {@code
     *     StopNotOnYourRoute}, {@code SameOutcomeAlreadyRecorded} or {@code OutcomeAlreadyRecorded}
     * @throws NotFound when no plan holds or held the stop or the route; the phone's outbox marks
     *     the row refused (ADR-121).
     * @throws IdempotencyKeyReused when the key was used before for another request, or its stored
     *     receipt is another call's: a {@code RecordedReport} case other than {@code Recorded} or
     *     {@code Held} (NFR-130)
     * @throws StaleVersion when another writer saved the stop's delivery or created the route's run
     *     meanwhile, or a concurrent send recorded the key first; the web adapter retries the call
     *     at once, up to three times, then answers 503 with {@code Retry-After} (ADR-121), and the
     *     phone's outbox backs off and resends it with the same key (ADR-087)
     */
    public ReportReceipt report(
            Actor actor, StopReport report, DeviceClock time, IdempotencyKey key, RequestDigest digest) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
