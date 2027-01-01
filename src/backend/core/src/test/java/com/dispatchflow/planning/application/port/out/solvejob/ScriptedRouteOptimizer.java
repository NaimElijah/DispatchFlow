package com.dispatchflow.planning.application.port.out.solvejob;

import com.dispatchflow.planning.application.port.out.OptimizerRefusedRequest;
import com.dispatchflow.planning.domain.plan.SolverName;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * {@link RouteOptimizer} that answers a daily solve with the answer it was given, or refuses the
 * request, and keeps each request it was asked. It can run an action while it "solves", so a test
 * can end the job meanwhile, as the watchdog would.
 */
public final class ScriptedRouteOptimizer implements RouteOptimizer {

    private final List<SolveRequest> asked = new ArrayList<>();
    private DailyAnswer answer;
    private Runnable meanwhile = () -> {};
    private boolean refuses;

    /**
     * Creates the optimizer.
     *
     * @param answer what it answers every daily solve
     */
    public ScriptedRouteOptimizer(DailyAnswer answer) {
        this.answer = Objects.requireNonNull(answer, "answer");
    }

    /**
     * Changes what it answers.
     *
     * @param next the answer
     */
    public void changeAnswerTo(DailyAnswer next) {
        this.answer = Objects.requireNonNull(next, "next");
    }

    /**
     * Runs an action during every later call, while its solve runs, before it answers.
     *
     * @param action what happens meanwhile
     */
    public void runDuringEachCall(Runnable action) {
        this.meanwhile = Objects.requireNonNull(action, "action");
    }

    /** From now on, it refuses every request, as one that breaks the contract. */
    public void refuseEveryRequest() {
        this.refuses = true;
    }

    /**
     * Returns each daily request it was asked.
     *
     * @return the requests, in order
     */
    public List<SolveRequest> asked() {
        return List.copyOf(asked);
    }

    @Override
    public DailyAnswer solve(SolveRequest request) {
        asked.add(request);
        meanwhile.run();
        if (refuses) {
            throw new OptimizerRefusedRequest("INVALID_REQUEST");
        }
        return answer;
    }

    /**
     * Not needed by any daily solve.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public ReoptimizationAnswer reoptimize(ReoptimizationRequest request) {
        throw new UnsupportedOperationException("no test runs a re-optimization yet");
    }

    /**
     * Not needed by any daily solve.
     *
     * @throws UnsupportedOperationException always
     */
    @Override
    public List<SolverName> listSolvers() {
        throw new UnsupportedOperationException("no test lists the solvers yet");
    }
}
