package com.dispatchflow.planning.application.port.out.plan;

import static com.dispatchflow.shared.AsSaved.saveInMemory;

import com.dispatchflow.planning.domain.PlanningError.PlanAlreadyExists;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Planning's plans, in memory, for application tests. It keeps the instances it is given, and does
 * to them what the JPA adapter's writes do: {@link #add} refuses a second uncancelled plan on a date
 * with {@code PlanAlreadyExists} naming the first, as the date's lock makes it (ADR-127 decision 9),
 * and {@link #save} refuses a plan whose version moved since it was loaded, as {@code VersionedSave}
 * does. Both publish the plan's events through {@code SaveEvents.publish} and move its version, by
 * {@link com.dispatchflow.shared.AsSaved#saveInMemory}.
 */
public final class InMemoryPlanRepository implements PlanRepository {

    private static final String KIND = "Plan";

    private final Map<PlanId, Plan> plans = new LinkedHashMap<>();
    private final Map<PlanId, Version> storedVersions = new HashMap<>();
    private final Deque<Plan> savedFirstByAnother = new ArrayDeque<>();

    /**
     * Keeps a plan a test built and saved, such as one of {@code PlanningFixtures.aPlan()}'s, at the
     * version it was saved at.
     *
     * @param saved the plan, saved at least once
     * @return this repository
     * @throws IllegalArgumentException when the plan was never saved
     */
    public InMemoryPlanRepository addSaved(Plan saved) {
        Version version = saved.savedVersion()
                .orElseThrow(() -> new IllegalArgumentException("a plan added as saved must have been saved"));
        plans.put(saved.id(), saved);
        storedVersions.put(saved.id(), version);
        return this;
    }

    /**
     * Makes the next saves each lose a race to another transaction that saved the same plan first:
     * each stores the next of {@code theirs} and throws {@code StaleVersion}, as the adapter's would.
     * What the losing caller changed is then no longer the instance kept, so its retry loads the
     * plan as the other transaction left it, as JPA's next transaction does.
     *
     * @param theirs the plan as each other transaction saved it, in the order the saves lose
     */
    public void loseTheNextSavesTo(List<Plan> theirs) {
        savedFirstByAnother.addAll(theirs);
    }

    /**
     * Every plan kept.
     *
     * @return the plans, in the order they were first kept
     */
    public List<Plan> all() {
        return List.copyOf(plans.values());
    }

    @Override
    public Optional<Plan> find(PlanId id) {
        return Optional.ofNullable(plans.get(id));
    }

    @Override
    public void add(Plan plan) {
        if (plan.savedVersion().isPresent()) {
            throw new IllegalArgumentException("add takes a plan never saved");
        }
        Optional<PlanId> existing = uncancelledId(plan.date());
        if (existing.isPresent()) {
            throw new RuleViolation(new PlanAlreadyExists(plan.date(), existing.get()));
        }
        saveInMemory(plan);
        plans.put(plan.id(), plan);
        storedVersions.put(plan.id(), plan.version());
    }

    @Override
    public void save(Plan plan) {
        Plan theirs = savedFirstByAnother.peek();
        if (theirs != null && theirs.id().equals(plan.id())) {
            savedFirstByAnother.remove();
            addSaved(theirs);
            throw new StaleVersion(KIND, plan.id().value());
        }
        Version stored = storedVersions.get(plan.id());
        if (stored == null) {
            throw new IllegalStateException("save takes a plan that was added or held");
        }
        if (!plan.version().equals(stored)) {
            throw new StaleVersion(KIND, plan.id().value());
        }
        saveInMemory(plan);
        plans.put(plan.id(), plan);
        storedVersions.put(plan.id(), plan.version());
    }

    @Override
    public Optional<Plan> findUncancelledOn(DeliveryDate date) {
        return uncancelledId(date).map(plans::get);
    }

    @Override
    public PlansOnDate findUncancelledIdOn(DeliveryDate date) {
        return new PlansOnDate(uncancelledId(date));
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<PlanId> listIdsWithUncheckedRoutes() {
        throw new UnsupportedOperationException("the in-memory plans don't track unchecked routes");
    }

    @Override
    public Optional<DeliveryDate> findDate(PlanId id) {
        return Optional.ofNullable(plans.get(id)).map(Plan::date);
    }

    /**
     * Not needed by any application test yet.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public Optional<PlanId> findUnfinishedOn(DeliveryDate date) {
        throw new UnsupportedOperationException("the in-memory plans don't find a date's unfinished plan");
    }

    private Optional<PlanId> uncancelledId(DeliveryDate date) {
        return plans.values().stream()
                .filter(plan -> plan.date().equals(date))
                .filter(plan -> !(plan.status() instanceof Plan.Status.Cancelled))
                .map(Plan::id)
                .findFirst();
    }
}
