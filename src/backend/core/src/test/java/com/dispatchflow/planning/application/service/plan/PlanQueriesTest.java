package com.dispatchflow.planning.application.service.plan;

import static com.dispatchflow.planning.application.service.ReadPlans.PLAN;
import static com.dispatchflow.planning.application.service.ReadPlans.VERSION;
import static com.dispatchflow.planning.application.service.ReadPlans.workspace;
import static com.dispatchflow.planning.domain.plan.PlanningFixtures.O1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.api.ActorRole;
import com.dispatchflow.fleet.application.api.FixedFleetFacts;
import com.dispatchflow.orders.application.api.FixedOrdersForDate;
import com.dispatchflow.planning.application.port.out.DatePlansView;
import com.dispatchflow.planning.application.port.out.InMemoryPlanningViews;
import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.service.DayToSolve;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.basis.SolveBasis;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.shared.DomainAssertions;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.SharedKernelError.DateOutOfRange;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The dispatcher's reads of a date's plans and of one plan (FR-15, FR-18, FR-24), over an in-memory
 * read side, and who may make them: an Admin or a Dispatcher, never an account that only drives
 * (BR-02, BR-41).
 */
class PlanQueriesTest {

    private static final Instant OPENED = Instant.parse("2027-06-14T12:00:00Z");
    private static final Plan.Status READY = new Plan.Status.Ready();
    private static final Plan.Status PUBLISHED = new Plan.Status.Published(RevisionNo.FIRST);

    private final Actor dispatcher = TestActors.dispatcher();
    private final Actor driver = TestActors.driver();
    private final InMemoryPlanningViews views = new InMemoryPlanningViews();
    private final PlanQueries queries = new PlanQueries(
            views,
            new FixedFleetFacts(DayToSolve.register(), DayToSolve.roster()),
            new FixedOrdersForDate(DayToSolve.orders()));

    // --- a date's plans

    @Test
    void GivenADateWithOnePlan_WhenTheDatesPlansAreListed_ThenItIsListedWithItsVersion() {
        views.add(workspace(READY, driver.account()), OPENED);

        DatePlansView plans = queries.listForDate(dispatcher, DayToSolve.TODAY);

        assertThat(plans)
                .isEqualTo(new DatePlansView(
                        DayToSolve.DATE, List.of(new DatePlansView.Entry(PLAN, VERSION, READY, OPENED))));
    }

    @Test
    void GivenADateWithNoPlan_WhenTheDatesPlansAreListed_ThenTheListIsEmpty() {
        assertThat(queries.listForDate(dispatcher, DayToSolve.TODAY))
                .isEqualTo(new DatePlansView(DayToSolve.DATE, List.of()));
    }

    @Test
    void GivenADriverOnlyAndADateWithAPlan_WhenTheDatesPlansAreListed_ThenTheListIsEmpty() {
        views.add(workspace(PUBLISHED, driver.account(), O1), OPENED);

        assertThat(queries.listForDate(driver, DayToSolve.TODAY).plans()).isEmpty();
    }

    @Test
    void GivenAYearPast9999_WhenTheDatesPlansAreListed_ThenDateOutOfRange() {
        LocalDate tooLate = LocalDate.of(10_000, 1, 1);

        DomainAssertions.assertRefused(() -> queries.listForDate(dispatcher, tooLate), new DateOutOfRange(tooLate));
    }

    // --- one plan

    @Test
    void GivenAReadyPlan_WhenTheWorkspaceIsRead_ThenItIsThePlansWorkspace() {
        PlanWorkspaceView ready = workspace(READY, driver.account(), O1);
        views.add(ready, OPENED);

        assertThat(queries.getWorkspace(dispatcher, PLAN)).isEqualTo(ready);
    }

    @Test
    void GivenAnAdmin_WhenTheWorkspaceIsRead_ThenTheyReadThePlan() {
        PlanWorkspaceView ready = workspace(READY, driver.account(), O1);
        views.add(ready, OPENED);

        assertThat(queries.getWorkspace(TestActors.admin(), PLAN)).isEqualTo(ready);
    }

    @Test
    void GivenADispatcherWhoAlsoDrives_WhenTheWorkspaceIsRead_ThenTheyReadThePlanAsADispatcher() {
        PlanWorkspaceView ready = workspace(READY, driver.account(), O1);
        views.add(ready, OPENED);
        Actor both = new Actor(
                dispatcher.account(), Set.of(ActorRole.DISPATCHER, ActorRole.DRIVER), dispatcher.callContext());

        assertThat(queries.getWorkspace(both, PLAN)).isEqualTo(ready);
    }

    @Test
    void GivenAnUnknownPlan_WhenTheWorkspaceIsRead_ThenNotFound() {
        PlanId unknown = PlanId.of(new UUID(1, 1));

        assertNotFound(dispatcher, unknown);
    }

    /** Every status a driver never sees (BR-41), and published, whose other routes aren't theirs (BR-02). */
    static Stream<Plan.Status> statuses() {
        return Stream.of(
                new Plan.Status.Draft(),
                new Plan.Status.Solving(new SolveBasis(JobId.of(new UUID(1, 2)), OPENED)),
                READY,
                new Plan.Status.Abandoned(),
                PUBLISHED);
    }

    @ParameterizedTest
    @MethodSource("statuses")
    void GivenADriverOnlyAndAPlan_WhenTheWorkspaceIsRead_ThenNotFoundAsForAPlanThatIsNotThere(Plan.Status status) {
        views.add(workspace(status, driver.account(), O1), OPENED);

        assertNotFound(driver, PLAN);
    }

    @Test
    void GivenAnAccountWithNoRole_WhenTheWorkspaceIsRead_ThenNotFound() {
        views.add(workspace(READY, driver.account(), O1), OPENED);

        assertNotFound(new Actor(driver.account(), Set.of(), driver.callContext()), PLAN);
    }

    private void assertNotFound(Actor actor, PlanId plan) {
        assertThatThrownBy(() -> queries.getWorkspace(actor, plan)).isInstanceOfSatisfying(NotFound.class, missing -> {
            assertThat(missing.kind()).isEqualTo("Plan");
            assertThat(missing.id()).isEqualTo(plan.value());
        });
    }
}
