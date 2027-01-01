package com.dispatchflow.planning;

import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.SolveRequestAssemblerChange;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenPlanChange;
import com.dispatchflow.planning.application.service.plan.OrderPlacementService;
import com.dispatchflow.planning.application.service.plan.PlanQueries;
import com.dispatchflow.planning.application.service.plan.PublishedRoutesService;
import com.dispatchflow.planning.application.service.plan.RequestSolve;
import com.dispatchflow.planning.application.service.plan.RequestSolveChange;
import com.dispatchflow.planning.application.service.plan.reaction.ApplySolveResult;
import com.dispatchflow.planning.application.service.plan.reaction.ApplySolveResultChange;
import com.dispatchflow.planning.application.service.plan.reaction.RecordSolveFailure;
import com.dispatchflow.planning.application.service.plan.reaction.RecordSolveFailureChange;
import com.dispatchflow.planning.application.service.plan.route.RouteQueries;
import com.dispatchflow.planning.application.service.plan.route.RouteQueriesChange;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJob;
import com.dispatchflow.planning.application.service.solvejob.RunSolveJobChange;
import com.dispatchflow.planning.application.service.solvejob.SolveQueries;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Planning's use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a throwing body is never wired (ADR-119 decision 4), but as below. {@code @Import} lets Spring
 * call each constructor, so none is written twice: no {@code @Bean} method and no scan. It stays
 * package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@code RunSolveJob}, {@code SolveRequestAssembler} and their {@code Change} classes are wired
 * before everything in them is built, since the daily lane's worker needs them (ADR-187 decision
 * 9): the daily work is built, and that for re-optimization and evaluation still throws. {@code
 * PlanQueries}, {@code RouteQueries} and {@code RouteQueriesChange} are wired the same way: the
 * reads a handler calls are built, and the rest still throw. A plan gets its routes from a daily
 * solve, which reads the date's stored fleet, roster and orders through Fleet's facts and {@code
 * OrdersForDate}.
 *
 * <p>{@code OrderPlacementService} is wired before it is built because Customers &amp; Orders'
 * order list takes it (ADR-214): its {@code listPlacementsOn} answers no entry, and its {@code
 * getPlacement} still throws, which nothing calls yet. {@code PublishedRoutesService} is wired only
 * because Live Operations' {@code StopProgressService}, which the same list takes, needs it in its
 * constructor: every body still throws, and nothing calls one yet.
 */
@Configuration(proxyBeanMethods = false)
@Import({
    ApplySolveResult.class,
    ApplySolveResultChange.class,
    OpenPlan.class,
    OpenPlanChange.class,
    OrderPlacementService.class,
    PlanQueries.class,
    PublishedRoutesService.class,
    RecordSolveFailure.class,
    RecordSolveFailureChange.class,
    RequestSolve.class,
    RequestSolveChange.class,
    RouteQueries.class,
    RouteQueriesChange.class,
    RunSolveJob.class,
    RunSolveJobChange.class,
    SolveQueries.class,
    SolveRequestAssembler.class,
    SolveRequestAssemblerChange.class
})
class PlanningConfiguration {}
