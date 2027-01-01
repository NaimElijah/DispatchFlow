package com.dispatchflow.planning.application.service;

import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.port.out.RouteView;
import com.dispatchflow.planning.domain.plan.CheckState;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.planning.domain.plan.RouteIndex;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.OrderId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StopId;
import com.dispatchflow.shared.Version;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Views of a plan as Planning's read side gives them, for the query services' tests: a plan of {@link
 * DayToSolve}'s date, in a status of the test's choice, with one route of {@code V1}.
 */
public final class ReadPlans {

    /** The plan every view here shows. */
    public static final PlanId PLAN = PlanId.of(PlanningFixtures.uuid(1_001));

    /** The plan's one route. */
    public static final RouteId ROUTE = RouteId.of(PlanningFixtures.uuid(1_002));

    /** The plan's version. */
    public static final Version VERSION = Version.of(7);

    private ReadPlans() {}

    /**
     * Returns the plan's workspace, with its one route.
     *
     * @param status the plan's status
     * @param driver the route's driver
     * @param orders the route's orders, in stop order
     * @return the workspace
     */
    public static PlanWorkspaceView workspace(Plan.Status status, AccountId driver, OrderId... orders) {
        return new PlanWorkspaceView(
                PLAN,
                DayToSolve.DATE,
                VERSION,
                status,
                List.of(route(status, driver, orders)),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                0,
                0);
    }

    private static RouteView route(Plan.Status status, AccountId driver, OrderId... orders) {
        List<RouteView.Stop> stops = new ArrayList<>();
        for (int i = 0; i < orders.length; i++) {
            stops.add(new RouteView.Stop(
                    StopId.of(PlanningFixtures.uuid(1_100 + i)),
                    orders[i],
                    Attempt.FIRST,
                    Optional.empty(),
                    Optional.empty()));
        }
        return new RouteView(
                PLAN,
                DayToSolve.DATE,
                status,
                ROUTE,
                RouteIndex.of(3),
                PlanningFixtures.V1,
                driver,
                Optional.empty(),
                CheckState.CHECKED,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                stops);
    }
}
