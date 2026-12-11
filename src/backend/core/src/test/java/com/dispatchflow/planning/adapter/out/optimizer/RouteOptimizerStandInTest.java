package com.dispatchflow.planning.adapter.out.optimizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.StandInProfiles;
import com.dispatchflow.planning.application.port.out.OptimizerUnavailable;
import com.dispatchflow.planning.application.port.out.ProblemFacts;
import com.dispatchflow.planning.application.port.out.SolveConfiguration;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.RouteOptimizer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.Seed;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.settings.PlanningSettings;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.web.security.ProcessEnvironment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * {@link RouteOptimizerStandIn} exists only under exactly {@code dev} or exactly {@code test}, and
 * answers a solve as an unreachable optimizer, with a WARN line naming #198, so a solve that gets this
 * far ends cleanly until the client is built (ADR-187 decision 8).
 */
class RouteOptimizerStandInTest {

    @RegisterExtension
    private final CapturedLogs logs = CapturedLogs.of(RouteOptimizerStandIn.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            // No variable a developer exported, such as SPRING_PROFILES_ACTIVE, reaches the profiles.
            .withInitializer(ProcessEnvironment.empty())
            .withUserConfiguration(RouteOptimizerStandIn.class);

    private ApplicationContextRunner under(String profiles) {
        return runner.withPropertyValues("spring.profiles.active=" + profiles);
    }

    /**
     * No profile, a deployment's own, and either stand-in profile beside it, which {@code
     * @Profile({"dev", "test"})} would let through.
     */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "prod", StandInProfiles.DEV + ",prod", StandInProfiles.TEST + ",prod"})
    void GivenADeployedProfile_WhenTheContextStarts_ThenNoRouteOptimizerStandInExists(String profiles) {
        under(profiles).run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(RouteOptimizer.class));
    }

    @Test
    void GivenOnlyTheTestProfile_WhenTheContextStarts_ThenTheRouteOptimizerStandInExists() {
        under(StandInProfiles.TEST)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(RouteOptimizerStandIn.class));
    }

    @Test
    void GivenOnlyTheDevProfile_WhenTheContextStarts_ThenTheRouteOptimizerStandInExists() {
        under(StandInProfiles.DEV)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(RouteOptimizerStandIn.class));
    }

    @Test
    void GivenADailySolve_WhenItIsAsked_ThenItFailsAsOptimizerUnavailableWithAWarningNamingTheJob() {
        JobId job = JobId.of(new UUID(0, 7));
        PlanningSettings settings = PlanningSettings.startingValues();
        ProblemFacts facts = new ProblemFacts(
                DeliveryDate.of(LocalDate.of(2027, 6, 15)),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                new ProblemFacts.TravelModel(
                        settings.travelBuckets(),
                        settings.buffer(),
                        settings.fixedVehicleCost(),
                        settings.departureAllowance(),
                        new SolveConfiguration.Factor(BigDecimal.valueOf(5)),
                        false),
                new TravelMatrix(List.of(), List.of(), List.of()));
        SolveRequest request = new SolveRequest(
                job,
                PlanId.of(new UUID(0, 8)),
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                Seed.of(1),
                facts,
                List.of(),
                List.of(),
                List.of());

        DailyAnswer answer = new RouteOptimizerStandIn().solve(request);

        assertThat(answer)
                .isEqualTo(new DailyAnswer.Failed(
                        SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), Optional.empty()));
        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("job", job.value()));
    }

    @Test
    void GivenAQuestionForTheSolvers_WhenItIsAsked_ThenOptimizerUnavailable() {
        assertThatThrownBy(() -> new RouteOptimizerStandIn().solvers()).isInstanceOf(OptimizerUnavailable.class);
    }
}
