package com.dispatchflow.planning.domain.solution;

import static com.dispatchflow.planning.domain.plan.PlanningFixtures.D1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V1;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V2;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.V3;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.routePlan;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solveTime;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.solvedRoute;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.uuid;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.violation;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.domain.PlanningError.SolutionRejected;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.drop.ExclusionCause;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.Version;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OptimizerResultsTest {

    private static final RouteId ROUTE = RouteId.of(uuid(42));

    @Test
    void GivenAnAcceptedReport_WhenItsSolutionIsTaken_ThenItHoldsTheReportsRoutesAndDrops() {
        ValidationReport report =
                ValidationReport.of(List.of(), List.of(solvedRoute(V1, D1, O1)), List.of(), List.of());

        ValidatedSolution solution = ValidatedSolution.of(report);

        assertThat(report.isAccepted()).isTrue();
        assertThat(solution.routes()).isEqualTo(report.routes());
        assertThat(solution.dropped()).isEmpty();
    }

    @Test
    void GivenAReportWithViolations_WhenItsSolutionIsTaken_ThenSolutionRejected() {
        ValidationReport report = ValidationReport.of(
                List.of(violation("BR-05", ROUTE), violation("BR-06", ROUTE)),
                List.of(solvedRoute(V1, D1, O1)),
                List.of(),
                List.of());

        assertRefused(() -> ValidatedSolution.of(report), new SolutionRejected(2));
    }

    @Test
    void GivenABr06ViolationOnARoute_WhenTheEvaluationIsAsked_ThenItBreaksThatRoutesShiftOnly() {
        RouteId other = RouteId.of(uuid(43));
        Evaluation evaluation = Evaluation.checked(
                Version.of(0),
                List.of(violation("BR-06", ROUTE), violation("BR-105", other)),
                List.of(new RouteTimes(ROUTE, V1, D1, routePlan(60_000), List.of())));

        assertThat(evaluation.breaksShift(ROUTE)).isTrue();
        assertThat(evaluation.breaksShift(other)).isFalse();
        assertThat(evaluation.returnTimeOf(ROUTE)).contains(solveTime(60_000));
        assertThat(evaluation.returnTimeOf(other)).isEmpty();
    }

    @Test
    void GivenARouteTheValidatorCouldntTime_WhenItsReturnIsAsked_ThenThereIsNone() {
        Evaluation evaluation = Evaluation.checked(
                Version.of(0), List.of(), List.of(new RouteTimes(ROUTE, V1, D1, Optional.empty(), List.of())));

        assertThat(evaluation.returnTimeOf(ROUTE)).isEmpty();
    }

    @Test
    void GivenAReportThatLeftVehiclesOut_WhenItsSolutionIsTaken_ThenItNamesEachWithItsCause() {
        List<ExcludedVehicle> excluded = List.of(
                new ExcludedVehicle(V2, ExclusionCause.DEPOT_WITHOUT_LOCATION),
                new ExcludedVehicle(V3, ExclusionCause.NO_ROAD_BETWEEN_DEPOTS));
        ValidationReport report = ValidationReport.of(List.of(), List.of(solvedRoute(V1, D1, O1)), List.of(), excluded);

        assertThat(report.excludedVehicles()).isEqualTo(excluded);
        assertThat(ValidatedSolution.of(report).excludedVehicles()).isEqualTo(excluded);
    }

    @Test
    void GivenOrphanedAndMovedStops_WhenTheRouteStabilityIsRead_ThenItIsTheirSum() {
        Duration none = Duration.ZERO;
        ObjectiveTerms terms = new ObjectiveTerms(
                Duration.ofSeconds(3_600),
                Duration.ofSeconds(10_000),
                none,
                none,
                Duration.ofSeconds(120),
                Duration.ofSeconds(600),
                Duration.ofSeconds(300));

        assertThat(terms.routeStability()).isEqualTo(Duration.ofSeconds(900));
    }

    @Test
    void GivenAnUnreachableOptimizer_WhenAnEvaluationSaysSo_ThenItJudgedNothing() {
        Evaluation evaluation = Evaluation.unavailable(Version.of(0));

        assertThat(evaluation.isAvailable()).isFalse();
        assertThat(evaluation.violations()).isEmpty();
        assertThat(evaluation.routes()).isEmpty();
    }
}
