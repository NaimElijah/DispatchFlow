package com.dispatchflow.planning.application.service.solvejob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.planning.application.port.out.InMemoryPlanningViews;
import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.application.service.ReadPlans;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Reading a solve's progress (FR-16, FR-65, FR-142): the server's time goes with the answer, so the
 * screen measures from it and not from its own clock, and an account that only drives reads none
 * (BR-41).
 */
class SolveQueriesTest {

    private static final JobId JOB = JobId.of(PlanningFixtures.uuid(1_201));
    private static final Instant REQUESTED = Instant.parse("2027-06-15T05:00:00Z");
    private static final Instant NOW = Instant.parse("2027-06-15T05:00:31.5Z");
    private static final SolveJob.Phase RUNNING =
            new SolveJob.Phase.Running(REQUESTED.plusSeconds(1), REQUESTED.plusSeconds(4));

    private final InMemoryPlanningViews views = new InMemoryPlanningViews();
    private final SolveQueries queries = new SolveQueries(views, new FixedClock(NOW, LocalDate.of(2027, 6, 15)));

    @Test
    void GivenARunningJob_WhenTheProgressIsRead_ThenAsOfIsTheServersNow() {
        views.add(running(REQUESTED));

        assertThat(queries.getProgress(TestActors.dispatcher(), JOB)).isEqualTo(running(NOW));
    }

    @Test
    void GivenAnUnknownJob_WhenTheProgressIsRead_ThenNotFound() {
        assertNotFound(TestActors.dispatcher());
    }

    @Test
    void GivenADriverOnly_WhenTheProgressIsRead_ThenNotFoundAsForAJobThatIsNotThere() {
        views.add(running(REQUESTED));

        assertNotFound(TestActors.driver());
    }

    private void assertNotFound(Actor actor) {
        assertThatThrownBy(() -> queries.getProgress(actor, JOB)).isInstanceOfSatisfying(NotFound.class, missing -> {
            assertThat(missing.kind()).isEqualTo("SolveJob");
            assertThat(missing.id()).isEqualTo(JOB.value());
        });
    }

    private static SolveProgressView running(Instant asOf) {
        return new SolveProgressView(
                JOB,
                ReadPlans.PLAN,
                Lane.DAILY,
                SolverName.OR_TOOLS,
                SolveLimit.DEFAULT_DAILY,
                REQUESTED,
                RUNNING,
                asOf);
    }
}
