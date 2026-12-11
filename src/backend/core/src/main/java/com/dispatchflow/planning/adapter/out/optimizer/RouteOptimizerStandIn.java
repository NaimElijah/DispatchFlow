package com.dispatchflow.planning.adapter.out.optimizer;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.planning.application.port.out.OptimizerUnavailable;
import com.dispatchflow.planning.application.port.out.solvejob.DailyAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationAnswer;
import com.dispatchflow.planning.application.port.out.solvejob.ReoptimizationRequest;
import com.dispatchflow.planning.application.port.out.solvejob.RouteOptimizer;
import com.dispatchflow.planning.application.port.out.solvejob.SolveRequest;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailureReason;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Stands in for {@link RouteOptimizer} until #198's client calls {@code optimization-api} and replaces
 * it (ADR-140 decision 10, ADR-187 decision 8). It answers every solve as the real client answers an
 * optimizer it can't reach, failed as <em>optimizer unavailable</em> with no stats (FR-65), so a solve
 * that gets this far ends cleanly and its plan leaves <em>solving</em>. Each answer logs one WARN line
 * naming #198, so nobody takes it for a real outage. The optimizer's solvers can't be listed, as its
 * port says of an unreachable optimizer.
 *
 * <p>It exists only where the stand-in session does, exactly {@code dev} or exactly {@code test}
 * ({@link StandInOnly}), so a deployment that still lacks the real client fails at startup.
 */
@Component
@StandInOnly
final class RouteOptimizerStandIn implements RouteOptimizer {

    /** Why it answers so, naming the ticket that builds the client. */
    static final String NO_CLIENT = "no optimizer client until #198";

    private static final Logger log = LoggerFactory.getLogger(RouteOptimizerStandIn.class);

    @Override
    public DailyAnswer solve(SolveRequest request) {
        log.atWarn().addKeyValue("job", request.job().value()).log("No optimizer client until #198: the solve fails");
        return new DailyAnswer.Failed(SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), Optional.empty());
    }

    @Override
    public ReoptimizationAnswer reoptimize(ReoptimizationRequest request) {
        log.atWarn()
                .addKeyValue("job", request.job().value())
                .log("No optimizer client until #198: the re-optimization fails");
        return new ReoptimizationAnswer.Failed(
                SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), Optional.empty());
    }

    @Override
    public List<SolverName> solvers() {
        throw new OptimizerUnavailable(NO_CLIENT);
    }
}
