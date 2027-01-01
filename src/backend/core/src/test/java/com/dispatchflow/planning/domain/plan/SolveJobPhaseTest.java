package com.dispatchflow.planning.domain.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.domain.solution.SolveStats;
import com.dispatchflow.planning.domain.solution.Violation;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.RouteId;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A solve job's phase rebuilt from its stored columns (ADR-178 decision 3), which the aggregate's own
 * getter and Planning's read side share. Some refusals are states the job table's CHECKs forbid, so
 * only a test of this method can reach them.
 */
class SolveJobPhaseTest {

    private static final Instant REQUESTED = Instant.parse("2027-06-14T12:00:00Z");
    private static final Instant CLAIMED = REQUESTED.plusSeconds(10);
    private static final Instant SEARCH = REQUESTED.plusSeconds(20);
    private static final Instant ENDED = REQUESTED.plusSeconds(60);
    private static final Instant EARLIER = REQUESTED.minusSeconds(1);
    private static final List<Violation> NO_VIOLATIONS = List.of();
    private static final List<Violation> VIOLATIONS =
            List.of(PlanningFixtures.violation("BR-03", RouteId.of(PlanningFixtures.uuid(900))));
    private static final Optional<SolveStats> NO_STATS = Optional.empty();
    private static final Optional<SolveStats> STATS = Optional.of(PlanningFixtures.someStats());
    private static final Optional<SolveStats> STATS_WITHOUT_A_COUNT =
            Optional.of(PlanningFixtures.statsWithoutAReachedCount());

    static Stream<Arguments> storedPhases() {
        return Stream.of(
                phaseCase("QUEUED", null, null, null, null, NO_VIOLATIONS, NO_STATS, new SolveJob.Phase.Queued()),
                phaseCase(
                        "BUILDING_MATRIX",
                        CLAIMED,
                        null,
                        null,
                        null,
                        NO_VIOLATIONS,
                        NO_STATS,
                        new SolveJob.Phase.BuildingMatrix(CLAIMED)),
                phaseCase(
                        "RUNNING",
                        CLAIMED,
                        SEARCH,
                        null,
                        null,
                        NO_VIOLATIONS,
                        NO_STATS,
                        new SolveJob.Phase.Running(CLAIMED, SEARCH)),
                phaseCase(
                        "SUCCEEDED",
                        CLAIMED,
                        SEARCH,
                        ENDED,
                        null,
                        NO_VIOLATIONS,
                        STATS,
                        new SolveJob.Phase.Succeeded(CLAIMED, SEARCH, ENDED)),
                phaseCase(
                        "FAILED",
                        null,
                        null,
                        ENDED,
                        SolveFailureReason.OPTIMIZER_UNAVAILABLE,
                        NO_VIOLATIONS,
                        NO_STATS,
                        new SolveJob.Phase.Failed(
                                SolveFailure.of(SolveFailureReason.OPTIMIZER_UNAVAILABLE), NO_STATS, ENDED)),
                phaseCase(
                        "FAILED",
                        null,
                        null,
                        ENDED,
                        SolveFailureReason.SOLVER_FAILED,
                        NO_VIOLATIONS,
                        STATS_WITHOUT_A_COUNT,
                        new SolveJob.Phase.Failed(
                                SolveFailure.of(SolveFailureReason.SOLVER_FAILED), STATS_WITHOUT_A_COUNT, ENDED)),
                phaseCase(
                        "FAILED",
                        null,
                        null,
                        ENDED,
                        SolveFailureReason.VALIDATOR_REJECTED,
                        VIOLATIONS,
                        STATS,
                        new SolveJob.Phase.Failed(SolveFailure.rejected(VIOLATIONS), STATS, ENDED)));
    }

    @ParameterizedTest(name = "{0}, {4}")
    @MethodSource("storedPhases")
    void GivenAPhasesColumns_WhenItIsRebuilt_ThenItIsThatPhaseWithWhatItKeeps(
            String kind,
            @Nullable Instant claimedAt,
            @Nullable Instant searchStartedAt,
            @Nullable Instant endedAt,
            @Nullable SolveFailureReason reason,
            List<Violation> violations,
            Optional<SolveStats> stats,
            SolveJob.Phase phase) {
        assertThat(SolveJob.Phase.ofStored(
                        kind, REQUESTED, claimedAt, searchStartedAt, endedAt, reason, violations, stats))
                .isEqualTo(phase);
    }

    static Stream<Arguments> damagedPhases() {
        String ownParts = "a phase keeps exactly its own times and a failure's reason";
        String order = "the phase's times are out of order";
        return Stream.of(
                damagedCase("an unknown name", "PAUSED", null, null, null, null, "the stored phase has no known name"),
                damagedCase("building its matrix with no claim", "BUILDING_MATRIX", null, null, null, null, ownParts),
                damagedCase("running with no search", "RUNNING", CLAIMED, null, null, null, ownParts),
                damagedCase("succeeded with no end", "SUCCEEDED", CLAIMED, SEARCH, null, null, ownParts),
                damagedCase("failed with no reason", "FAILED", null, null, ENDED, null, ownParts),
                damagedCase("queued with a claim", "QUEUED", CLAIMED, null, null, null, ownParts),
                damagedCase(
                        "running with a reason",
                        "RUNNING",
                        CLAIMED,
                        SEARCH,
                        null,
                        SolveFailureReason.OVERRAN,
                        ownParts),
                damagedCase("a claim before the request", "BUILDING_MATRIX", EARLIER, null, null, null, order),
                damagedCase("a search before the claim", "RUNNING", SEARCH, CLAIMED, null, null, order),
                damagedCase("an end before the search", "SUCCEEDED", CLAIMED, ENDED, SEARCH, null, order),
                damagedCase(
                        "a failure before the request",
                        "FAILED",
                        null,
                        null,
                        EARLIER,
                        SolveFailureReason.OVERRAN,
                        order));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedPhases")
    void GivenColumnsThatFitNoPhase_WhenItIsRebuilt_ThenStoredStateInvalid(
            String damage,
            String kind,
            @Nullable Instant claimedAt,
            @Nullable Instant searchStartedAt,
            @Nullable Instant endedAt,
            @Nullable SolveFailureReason reason,
            String detail) {
        assertRefused(
                () -> SolveJob.Phase.ofStored(
                        kind, REQUESTED, claimedAt, searchStartedAt, endedAt, reason, NO_VIOLATIONS, NO_STATS),
                "SolveJob",
                detail);
    }

    static Stream<Arguments> damagedEnds() {
        return Stream.of(
                Arguments.of(
                        "violations on a job that hasn't failed",
                        null,
                        VIOLATIONS,
                        NO_STATS,
                        "SolveJob",
                        "violations belong to a failed job"),
                Arguments.of(
                        "stats on a job that hasn't ended",
                        null,
                        NO_VIOLATIONS,
                        STATS,
                        "SolveJob",
                        "a succeeded daily job keeps its stats, and only an ended job has any"),
                Arguments.of(
                        "a rejection whose stats have no replay count",
                        SolveFailureReason.VALIDATOR_REJECTED,
                        VIOLATIONS,
                        STATS_WITHOUT_A_COUNT,
                        "SolveJob",
                        "a job that kept or refused a solution keeps the count that replays its search"),
                Arguments.of(
                        "a rejection with no violations",
                        SolveFailureReason.VALIDATOR_REJECTED,
                        NO_VIOLATIONS,
                        STATS,
                        "SolveFailure",
                        "violations are listed exactly for a rejection or an unhonoured lock"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("damagedEnds")
    void GivenViolationsOrStatsThatDontFitThePhase_WhenItIsRebuilt_ThenStoredStateInvalid(
            String damage,
            @Nullable SolveFailureReason reason,
            List<Violation> violations,
            Optional<SolveStats> stats,
            String subject,
            String detail) {
        boolean failed = reason != null;
        assertRefused(
                () -> SolveJob.Phase.ofStored(
                        failed ? "FAILED" : "QUEUED",
                        REQUESTED,
                        null,
                        null,
                        failed ? ENDED : null,
                        reason,
                        violations,
                        stats),
                subject,
                detail);
    }

    private static void assertRefused(Runnable rebuild, String subject, String detail) {
        assertThatThrownBy(rebuild::run).isInstanceOfSatisfying(StoredStateInvalid.class, invalid -> {
            assertThat(invalid.subject()).isEqualTo(subject);
            assertThat(invalid.detail()).isEqualTo(detail);
        });
    }

    private static Arguments phaseCase(
            String kind,
            @Nullable Instant claimedAt,
            @Nullable Instant searchStartedAt,
            @Nullable Instant endedAt,
            @Nullable SolveFailureReason reason,
            List<Violation> violations,
            Optional<SolveStats> stats,
            SolveJob.Phase phase) {
        return Arguments.of(kind, claimedAt, searchStartedAt, endedAt, reason, violations, stats, phase);
    }

    private static Arguments damagedCase(
            String damage,
            String kind,
            @Nullable Instant claimedAt,
            @Nullable Instant searchStartedAt,
            @Nullable Instant endedAt,
            @Nullable SolveFailureReason reason,
            String detail) {
        return Arguments.of(damage, kind, claimedAt, searchStartedAt, endedAt, reason, detail);
    }
}
