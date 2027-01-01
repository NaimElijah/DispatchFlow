package com.dispatchflow.planning.adapter.out.persistence.plan;

import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.shared.PlanId;
import java.util.function.Consumer;

/**
 * Keeps a {@code PlanBuilder}'s plan in PostgreSQL between its commands, for the tests of what reads
 * it: each command loads the plan, changes it and saves it in a transaction of its own, as a use case
 * does, and the plan is then loaded again in another.
 */
public final class StoredPlans implements PlanningFixtures.Saves {

    private final PlanRepository plans;
    private final Transactions transactions;

    /**
     * Creates the store.
     *
     * @param plans the real repository
     * @param transactions runs each command in a transaction
     */
    public StoredPlans(PlanRepository plans, Transactions transactions) {
        this.plans = plans;
        this.transactions = transactions;
    }

    @Override
    public Plan added(Plan opened) {
        transactions.inTransaction(() -> plans.add(opened));
        return loaded(opened.id());
    }

    @Override
    public Plan changed(Plan plan, Consumer<Plan> command) {
        transactions.inTransaction(() -> {
            Plan stored = plans.find(plan.id()).orElseThrow();
            command.accept(stored);
            plans.save(stored);
        });
        return loaded(plan.id());
    }

    private Plan loaded(PlanId plan) {
        return transactions.inTransaction(() -> plans.find(plan).orElseThrow());
    }
}
