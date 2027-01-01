package com.dispatchflow.planning.application.port.out.plan;

import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.List;
import java.util.Optional;

/**
 * Where plans are kept, whole: a plan with its routes, stops, drops, excluded vehicles, pins,
 * violations and journal, never its past revisions (DL §3.6, §4.4 "What {@code Plan} loads",
 * ADR-059). The persistence adapter loads a plan whole, and the plan's {@code @PostLoad} check then
 * checks it (ADR-126). It appends a plan's pending revision as rows when it saves it, and stores
 * the events it raised with the change, in the same transaction (DL §3.6, ADR-064). Opening a plan
 * takes its date's lock, and a partial unique index on the date backs one uncancelled plan per date
 * (BR-34).
 */
public interface PlanRepository {

    /**
     * Loads a plan whole by its ID.
     *
     * @param id the plan
     * @return the plan, or empty when no plan has the ID
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored plan breaks its load check
     */
    Optional<Plan> find(PlanId id);

    /**
     * A plan's delivery date, read alone, without building the plan: for a step that needs nothing
     * else of it, such as a solve job's claim, so a plan whose stored state its load check refuses
     * fails where it is read whole, after the claim, and never stops the lane's queue (ADR-187).
     *
     * @param id the plan
     * @return its date, or empty when no plan has the ID
     */
    Optional<DeliveryDate> findDate(PlanId id);

    /**
     * Adds a newly opened plan, in the caller's transaction.
     *
     * @param plan the plan, never saved
     * @throws com.dispatchflow.shared.RuleViolation with Planning's {@code PlanAlreadyExists} when
     *     another uncancelled plan for the date was stored first, a race the read missed: the date's
     *     lock puts two openings in order, and a partial unique index backs it (BR-34). It is
     *     thrown before anything is written; let it leave the caller's transaction, which then
     *     rolls back
     * @throws org.springframework.transaction.IllegalTransactionStateException when no read-write
     *     transaction is open
     */
    void add(Plan plan);

    /**
     * Saves a changed plan with its version check, appends its pending revision, and stores the
     * events it raised, in the caller's transaction (BR-76, ADR-057, ADR-059).
     *
     * @param plan the plan, at the version it was loaded at
     * @throws StaleVersion when the plan changed since it was loaded
     */
    void save(Plan plan);

    /**
     * The date's uncancelled plan, loaded whole, which the listeners on an order's events and Live
     * Operations' calls change once they are built (FR-207, FR-315, FR-316, FR-404).
     *
     * @param date the date
     * @return the plan, or empty when the date has none
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored plan breaks its load check
     */
    Optional<Plan> findUncancelledOn(DeliveryDate date);

    /**
     * Reads the ID of the date's uncancelled plan, if it has one, which opening a plan judges
     * (BR-34, ADR-101).
     *
     * @param date the date
     * @return the date's plans as {@code Plan.open} takes them
     */
    PlansOnDate findUncancelledIdOn(DeliveryDate date);

    /**
     * The ready or published plans with a route not yet checked, which the re-check job evaluates
     * once it is built (FR-304, FR-395, NFR-42, ADR-058).
     *
     * @return the plans, each once
     */
    List<PlanId> listIdsWithUncheckedRoutes();

    /**
     * The date's plan that the midnight job completes or abandons once it is built: draft, solving,
     * ready or published (BR-102, BR-127). There is at most one, because a date has at most one
     * uncancelled plan (BR-34).
     *
     * @param date the date that just ended
     * @return the plan, or empty when the date has none left to close
     */
    Optional<PlanId> findUnfinishedOn(DeliveryDate date);
}
