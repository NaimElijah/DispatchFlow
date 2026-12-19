package com.dispatchflow.planning.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.RevisionNo;
import com.dispatchflow.planning.domain.basis.SolveBasis;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.DomainError;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The {@code kind} each sealed value is written with (ADR-155 decision 2). The mappers name each one
 * themselves, so a renamed record changes no answer; this holds every name to its record's {@code
 * codeOf}, the name a problem's {@code params} give the same variant.
 */
class ContractKindsTest {

    private static final Instant WHEN = Instant.parse("2027-06-14T12:00:00Z");
    private static final PinTarget TO_VEHICLE = new PinTarget.ToVehicle(PlanningFixtures.V1);
    private static final PinTarget TO_DRIVER = new PinTarget.ToDriver(PlanningFixtures.D1);

    private static final List<Plan.Status> STATUSES = List.of(
            new Plan.Status.Draft(),
            new Plan.Status.Solving(new SolveBasis(JobId.of(PlanningFixtures.uuid(1)), WHEN)),
            new Plan.Status.Ready(),
            new Plan.Status.Published(RevisionNo.FIRST),
            new Plan.Status.Completed(RevisionNo.FIRST),
            new Plan.Status.Cancelled(RevisionNo.FIRST, WHEN),
            new Plan.Status.Abandoned());
    private static final List<SolveJob.Phase> PHASES = List.of(
            new SolveJob.Phase.Queued(),
            new SolveJob.Phase.BuildingMatrix(WHEN),
            new SolveJob.Phase.Running(WHEN, WHEN),
            new SolveJob.Phase.Succeeded(WHEN, WHEN, WHEN),
            new SolveJob.Phase.Failed(SolveFailure.of(SolveFailureReason.OVERRAN), Optional.empty(), WHEN));
    private static final List<DropReason> DROP_REASONS = List.of(
            new DropReason.MissingLocation(),
            new DropReason.NoVehicleAvailable(),
            new DropReason.UnreachableLocation(),
            new DropReason.RemovedByDispatcher(),
            new DropReason.PinNotHonoured(TO_VEHICLE, true),
            new DropReason.Capacity(kilograms(2), litres(2), kilograms(1), litres(1)),
            new DropReason.TimeWindow(PlanningFixtures.dayAt(1), PlanningFixtures.at(2)),
            new DropReason.Shift(PlanningFixtures.dayAt(1), PlanningFixtures.at(2)),
            new DropReason.DepotHours(PlanningFixtures.dayAt(1), PlanningFixtures.at(2)),
            new DropReason.VehicleLimit(),
            new DropReason.Displaced());
    private static final List<PinTarget> PIN_TARGETS = List.of(TO_VEHICLE, TO_DRIVER);

    static Stream<Arguments> writtenKinds() {
        return Stream.of(
                        STATUSES.stream()
                                .map(status -> Arguments.of(
                                        status, PlanMapper.toDto(status).getKind())),
                        PHASES.stream()
                                .map(phase -> Arguments.of(
                                        phase, SolveProgressMapper.toDto(phase).getKind())),
                        DROP_REASONS.stream()
                                .map(reason -> Arguments.of(
                                        reason, PlanMapper.toDto(reason).getKind())),
                        PIN_TARGETS.stream()
                                .map(target -> Arguments.of(
                                        target, PlanMapper.toDto(target).getKind())))
                .flatMap(kinds -> kinds);
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("writtenKinds")
    void GivenEachSealedVariant_WhenItsKindIsWritten_ThenItIsItsRecordsCodeOf(Object variant, Enum<?> kind) {
        assertThat(kind).hasToString(DomainError.codeOf(variant.getClass()));
    }

    @Test
    void GivenTheSealedValues_WhenTheVariantsAboveAreCounted_ThenNoneIsLeftOut() {
        assertThat(classesOf(STATUSES)).containsExactlyInAnyOrder(Plan.Status.class.getPermittedSubclasses());
        assertThat(classesOf(PHASES)).containsExactlyInAnyOrder(SolveJob.Phase.class.getPermittedSubclasses());
        assertThat(classesOf(DROP_REASONS)).containsExactlyInAnyOrder(DropReason.class.getPermittedSubclasses());
        assertThat(classesOf(PIN_TARGETS)).containsExactlyInAnyOrder(PinTarget.class.getPermittedSubclasses());
    }

    private static List<Class<?>> classesOf(List<?> variants) {
        return variants.stream().<Class<?>>map(Object::getClass).toList();
    }

    private static Weight kilograms(int amount) {
        return Weight.kilograms(BigDecimal.valueOf(amount));
    }

    private static Volume litres(int amount) {
        return Volume.litres(BigDecimal.valueOf(amount));
    }
}
