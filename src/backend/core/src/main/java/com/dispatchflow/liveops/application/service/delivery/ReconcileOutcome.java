package com.dispatchflow.liveops.application.service.delivery;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.liveops.application.port.out.LiveUpdates;
import com.dispatchflow.liveops.application.port.out.PushNotifier;
import com.dispatchflow.liveops.events.OutcomeRecorded;
import com.dispatchflow.planning.application.api.ReconcileLateOutcome;
import com.dispatchflow.planning.application.api.RouteMembership;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;

/**
 * Live Operations' own listener on {@code OutcomeRecorded}: an accepted fact stands, so the plan
 * follows it (DL §8 step 2, BR-89, BR-130, ADR-101). It asks Planning's {@link RouteMembership}
 * where the stop is now. When the current revision disagrees with the route that served it, it
 * raises the dispatcher's <em>late report</em> alert first, from the {@code WhereaboutsFact}, in a
 * transaction of its own, {@link ReconcileOutcomeChange#apply}, stored with the plan and its date
 * that the same {@code MembershipFact} gives from the stored revisions, so an alert on a plan
 * cancelled since has both. The alert names the route the stop left when it is now on another
 * ({@code OnAnotherRoute}), and none when it was dropped or cancelled. Then, after that commit, it
 * calls Planning's {@link
 * ReconcileLateOutcome}, a use case that opens its own transaction and tells Planning's screens
 * after its own commit (ADR-121, ADR-129).
 *
 * <p>The alert comes first so that a failure between the two steps can't lose it (BR-89). Raised
 * after Planning's commit, a failure before the alert's own commit would leave the plan reconciled,
 * and the retried event would find the stop where the fact puts it and raise nothing. Raised first,
 * a retry finds the plan still disagreeing and reconciles it, and the alert's dedupe key, one per
 * stop, makes the repeated alert harmless.
 *
 * <p>Delivery is at least once (ADR-064). Both steps are idempotent: the alert's dedupe key stores
 * it once (ADR-107), and reconciling a stop already where the fact puts it changes nothing, so it
 * records no {@code ProcessedEvents} pair.
 *
 * <p>Right after the alert's commit, before Planning's call, it tells the open screens of the alert
 * raised through {@link LiveUpdates}, and calls {@link PushNotifier#alertStaff}, so a staff phone
 * app in the background learns of it (FR-405, ADR-083). Pushing before Planning's call means that
 * a failure there, whose retry finds the alert's key taken and raises nothing, loses no push.
 *
 * <p>To Be Implemented. The push through {@link PushNotifier} is built after the rest. Rows: DL §8,
 * FR-157, BR-89, BR-130.
 */
public final class ReconcileOutcome {

    private final PushNotifier pushNotifier;
    private final LiveUpdates liveUpdates;
    private final ReconcileLateOutcome reconcileLateOutcome;
    private final ReconcileOutcomeChange change;

    /**
     * Creates the listener's use case.
     *
     * @param pushNotifier the staff's phones, told of each alert raised
     * @param liveUpdates the open screens
     * @param reconcileLateOutcome Planning's reconciliation of a late outcome, called after the
     *     alert's commit
     * @param change the late-report alert's transaction
     */
    public ReconcileOutcome(
            PushNotifier pushNotifier,
            LiveUpdates liveUpdates,
            ReconcileLateOutcome reconcileLateOutcome,
            ReconcileOutcomeChange change) {
        this.pushNotifier = pushNotifier;
        this.liveUpdates = liveUpdates;
        this.reconcileLateOutcome = reconcileLateOutcome;
        this.change = change;
    }

    /**
     * Alerts the dispatcher when the current plan disagrees with an accepted outcome, and then
     * reconciles the plan with it.
     *
     * <p>To Be Implemented.
     *
     * @param event the recorded outcome
     * @param call the listener's server step, which Planning's call and the audit record carry
     * @throws NotFound when no plan holds or held the stop, so the event is delivered again
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code PlanNotPublished} or
     *     {@code RouteNotInPlan}, which only a bug gives, so the event is delivered again; once
     *     alerting is built, it then alerts the team (DL §12)
     * @throws StaleVersion when Planning's plan changed meanwhile; the listener adapter retries the
     *     event at once, up to three times (DL §11)
     */
    public void on(OutcomeRecorded event, CallContext call) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
