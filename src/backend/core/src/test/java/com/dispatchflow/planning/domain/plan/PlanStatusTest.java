package com.dispatchflow.planning.domain.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.basis.SolveBasis;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A plan's status rebuilt from its stored columns (ADR-178 decision 3), which the aggregate's own
 * getter and Planning's read side share. The refusals are the states the plan table's CHECKs forbid,
 * so only a test of this method can reach them.
 */
class PlanStatusTest {

    private static final JobId JOB = JobId.of(new UUID(1, 1));
    private static final Instant REQUESTED = Instant.parse("2027-06-14T12:00:00Z");
    private static final Instant CANCELLED = Instant.parse("2027-06-14T13:00:00Z");
    private static final RevisionNo REVISION = RevisionNo.FIRST;

    static Stream<Arguments> storedStates() {
        return Stream.of(
                Arguments.of("DRAFT", null, null, null, null, new Plan.Status.Draft()),
                Arguments.of(
                        "SOLVING", JOB, REQUESTED, null, null, new Plan.Status.Solving(new SolveBasis(JOB, REQUESTED))),
                Arguments.of("READY", null, null, null, null, new Plan.Status.Ready()),
                Arguments.of("PUBLISHED", null, null, REVISION, null, new Plan.Status.Published(REVISION)),
                Arguments.of("COMPLETED", null, null, REVISION, null, new Plan.Status.Completed(REVISION)),
                Arguments.of(
                        "CANCELLED", null, null, REVISION, CANCELLED, new Plan.Status.Cancelled(REVISION, CANCELLED)),
                Arguments.of("ABANDONED", null, null, null, null, new Plan.Status.Abandoned()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("storedStates")
    void GivenAStatusColumns_WhenItIsRebuilt_ThenItIsThatStatusWithWhatItKeeps(
            String kind,
            @Nullable JobId job,
            @Nullable Instant requestedAt,
            @Nullable RevisionNo revision,
            @Nullable Instant cancelledAt,
            Plan.Status status) {
        assertThat(Plan.Status.ofStored(kind, job, requestedAt, revision, cancelledAt))
                .isEqualTo(status);
    }

    static Stream<Arguments> damagedStates() {
        return Stream.of(
                Arguments.of("an unknown name", "PAUSED", null, null, null, null),
                Arguments.of("a name in another case", "ready", null, null, null, null),
                Arguments.of("solving with no job", "SOLVING", null, REQUESTED, null, null),
                Arguments.of("solving with no request time", "SOLVING", JOB, null, null, null),
                Arguments.of("ready with a job", "READY", JOB, REQUESTED, null, null),
                Arguments.of("published with no revision", "PUBLISHED", null, null, null, null),
                Arguments.of("completed with no revision", "COMPLETED", null, null, null, null),
                Arguments.of("draft with a revision", "DRAFT", null, null, REVISION, null),
                Arguments.of("cancelled with no time", "CANCELLED", null, null, REVISION, null),
                Arguments.of("cancelled with no revision", "CANCELLED", null, null, null, CANCELLED),
                Arguments.of("published with a cancellation", "PUBLISHED", null, null, REVISION, CANCELLED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedStates")
    void GivenColumnsThatFitNoStatus_WhenItIsRebuilt_ThenStoredStateInvalid(
            String damage,
            String kind,
            @Nullable JobId job,
            @Nullable Instant requestedAt,
            @Nullable RevisionNo revision,
            @Nullable Instant cancelledAt) {
        assertThatThrownBy(() -> Plan.Status.ofStored(kind, job, requestedAt, revision, cancelledAt))
                .isInstanceOfSatisfying(
                        StoredStateInvalid.class,
                        invalid -> assertThat(invalid.subject()).isEqualTo("Plan"));
    }
}
