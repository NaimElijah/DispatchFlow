package com.dispatchflow.planning;

import com.dispatchflow.planning.application.service.SolveRequestAssembler;
import com.dispatchflow.planning.application.service.SolveRequestAssemblerChange;
import com.dispatchflow.planning.application.service.plan.OpenPlan;
import com.dispatchflow.planning.application.service.plan.OpenPlanChange;
import com.dispatchflow.planning.application.service.plan.PlanQueries;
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
 * <p>{@code SolveRequestAssembler} and {@code RunSolveJobChange} are wired with their daily bodies
 * built and their re-optimization's and evaluation's still throwing, since the daily lane's worker
 * needs them whole (ADR-187 decision 9). {@code PlanQueries}, {@code RouteQueries} and {@code
 * RouteQueriesChange} are wired the same way: the planning screen's reads are built, and no handler
 * calls the ones that still throw. A route's line also needs Fleet's and Customers &amp; Orders' facts,
 * whose services throw until #210 and #211: no plan holds a route before then under {@code just dev},
 * though the tests' and {@code just core-run}'s seed stand-ins serve them already (#113).
 */
@Configuration(proxyBeanMethods = false)
@Import({
    ApplySolveResult.class,
    ApplySolveResultChange.class,
    OpenPlan.class,
    OpenPlanChange.class,
    PlanQueries.class,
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
