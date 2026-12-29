package com.dispatchflow.planning.application.port.out;

import static com.dispatchflow.planning.domain.plan.CheckState.CHECKED;
import static com.dispatchflow.planning.domain.plan.CheckState.NOT_YET_CHECKED;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.violation;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.application.port.out.PlanWorkspaceView.RuleCheck;
import com.dispatchflow.planning.application.service.ReadPlans;
import com.dispatchflow.planning.domain.plan.CheckState;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.solution.Violation;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What the validator says of a plan's routes, from its violations and each route's check (FR-395). */
class PlanWorkspaceViewTest {

    private static final Violation OPEN = violation("BR-06", ReadPlans.ROUTE);

    @Test
    void GivenEveryRouteCheckedAndNoViolation_WhenTheRuleCheckIsRead_ThenEveryRuleIsKept() {
        assertThat(planWith(List.of(), CHECKED, CHECKED).ruleCheck()).contains(RuleCheck.EVERY_RULE_KEPT);
    }

    @Test
    void GivenAnOpenViolation_WhenTheRuleCheckIsRead_ThenRulesAreBroken() {
        assertThat(planWith(List.of(OPEN), CHECKED).ruleCheck()).contains(RuleCheck.RULES_BROKEN);
    }

    @Test
    void GivenOneOfTwoRoutesChangedSinceItsCheck_WhenTheRuleCheckIsRead_ThenItIsNotYetChecked() {
        assertThat(planWith(List.of(), CHECKED, NOT_YET_CHECKED).ruleCheck()).contains(RuleCheck.NOT_YET_CHECKED);
    }

    /** What is known to be broken comes before what isn't known. */
    @Test
    void GivenAViolationAndARouteChangedSinceItsCheck_WhenTheRuleCheckIsRead_ThenRulesAreBroken() {
        assertThat(planWith(List.of(OPEN), NOT_YET_CHECKED).ruleCheck()).contains(RuleCheck.RULES_BROKEN);
    }

    @Test
    void GivenAPlanWithNoRoute_WhenTheRuleCheckIsRead_ThenThereIsNone() {
        assertThat(planWith(List.of()).ruleCheck()).isEmpty();
    }

    private static PlanWorkspaceView planWith(List<Violation> violations, CheckState... routes) {
        Plan.Status ready = new Plan.Status.Ready();
        return new PlanWorkspaceView(
                ReadPlans.PLAN,
                ReadPlans.workspace(ready, D1).date(),
                ReadPlans.VERSION,
                ready,
                Stream.of(routes).map(check -> routeChecked(ready, check)).toList(),
                List.of(),
                List.of(),
                List.of(),
                violations,
                0,
                0);
    }

    private static RouteView routeChecked(Plan.Status status, CheckState check) {
        RouteView route = ReadPlans.workspace(status, D1, O1).routes().getFirst();
        return new RouteView(
                route.plan(),
                route.date(),
                route.planStatus(),
                route.route(),
                route.index(),
                V1,
                route.driver(),
                route.lock(),
                check,
                route.withdrawal(),
                route.times(),
                route.confirmedReturn(),
                route.stops());
    }
}
