package com.dispatchflow.planning.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.SolveLimit;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.plan.PlanningFixtures;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.planning.domain.plan.SolverName;
import com.dispatchflow.planning.domain.solution.SolveFailure;
import com.dispatchflow.planning.events.Lane;
import com.dispatchflow.planning.events.SolveFailureReason;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.adapter.in.web.model.DropDepotHoursDto;
import com.dispatchflow.shared.adapter.in.web.model.DropPinNotHonouredDto;
import com.dispatchflow.shared.adapter.in.web.model.DropReasonDto;
import com.dispatchflow.shared.adapter.in.web.model.DropShiftDto;
import com.dispatchflow.shared.adapter.in.web.model.DropTimeWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.PinToDriverDto;
import com.dispatchflow.shared.adapter.in.web.model.PinToVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveBuildingMatrixDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveFailedDto;
import com.dispatchflow.shared.adapter.in.web.model.SolvePhaseDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveProgressDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveRunningDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveSucceededDto;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Each value lands in its own field. Many of these types hold two or three times, which the compiler
 * lets a mapper swap, so every time here is a different one.
 */
class ContractFieldsTest {

    private static final Instant REQUESTED = Instant.parse("2027-06-15T05:00:00Z");
    private static final Instant CLAIMED = REQUESTED.plusSeconds(1);
    private static final Instant SEARCH = REQUESTED.plusSeconds(2);
    private static final Instant ENDED = REQUESTED.plusSeconds(3);
    private static final Instant AS_OF = REQUESTED.plusSeconds(4);

    /**
     * 09:00 on {@code PlanningFixtures}' date, in seconds after midnight: the limit of each drop
     * below. The next constant, 09:20, is the earliest time, past that limit.
     */
    private static final long NINE = 32_400;

    private static final long TWENTY_PAST_NINE = 33_600;
    private static final OffsetDateTime LIMIT = OffsetDateTime.parse("2027-06-15T06:00:00Z");
    private static final OffsetDateTime EARLIEST = OffsetDateTime.parse("2027-06-15T06:20:00Z");

    static Stream<Arguments> dropReasonsWithFacts() {
        return Stream.of(
                Arguments.of(
                        new DropReason.TimeWindow(
                                PlanningFixtures.daySeconds(NINE), PlanningFixtures.solveTime(TWENTY_PAST_NINE)),
                        new DropTimeWindowDto(DropTimeWindowDto.KindEnum.TIME_WINDOW, LIMIT, EARLIEST)),
                Arguments.of(
                        new DropReason.Shift(
                                PlanningFixtures.daySeconds(NINE), PlanningFixtures.solveTime(TWENTY_PAST_NINE)),
                        new DropShiftDto(DropShiftDto.KindEnum.SHIFT, LIMIT, EARLIEST)),
                Arguments.of(
                        new DropReason.DepotHours(
                                PlanningFixtures.daySeconds(NINE), PlanningFixtures.solveTime(TWENTY_PAST_NINE)),
                        new DropDepotHoursDto(DropDepotHoursDto.KindEnum.DEPOT_HOURS, LIMIT, EARLIEST)),
                Arguments.of(
                        new DropReason.PinNotHonoured(new PinTarget.ToVehicle(PlanningFixtures.V1), true),
                        new DropPinNotHonouredDto(
                                DropPinNotHonouredDto.KindEnum.PIN_NOT_HONOURED,
                                new PinToVehicleDto(PinToVehicleDto.KindEnum.TO_VEHICLE, PlanningFixtures.V1.value()),
                                true)),
                Arguments.of(
                        new DropReason.PinNotHonoured(new PinTarget.ToDriver(PlanningFixtures.D1), false),
                        new DropPinNotHonouredDto(
                                DropPinNotHonouredDto.KindEnum.PIN_NOT_HONOURED,
                                new PinToDriverDto(PinToDriverDto.KindEnum.TO_DRIVER, PlanningFixtures.D1.value()),
                                false)));
    }

    @ParameterizedTest
    @MethodSource("dropReasonsWithFacts")
    void GivenADropReasonWithAFact_WhenItIsWritten_ThenEachPartIsInItsOwnField(
            DropReason reason, DropReasonDto written) {
        assertThat(PlanMapper.toDto(reason)).isEqualTo(written);
    }

    static Stream<Arguments> phasesWithTimes() {
        return Stream.of(
                Arguments.of(
                        new SolveJob.Phase.BuildingMatrix(CLAIMED),
                        new SolveBuildingMatrixDto(
                                SolveBuildingMatrixDto.KindEnum.BUILDING_MATRIX, ContractTimes.of(CLAIMED))),
                Arguments.of(
                        new SolveJob.Phase.Running(CLAIMED, SEARCH),
                        new SolveRunningDto(
                                SolveRunningDto.KindEnum.RUNNING, ContractTimes.of(CLAIMED), ContractTimes.of(SEARCH))),
                Arguments.of(
                        new SolveJob.Phase.Succeeded(CLAIMED, SEARCH, ENDED),
                        new SolveSucceededDto(
                                SolveSucceededDto.KindEnum.SUCCEEDED,
                                ContractTimes.of(CLAIMED),
                                ContractTimes.of(SEARCH),
                                ContractTimes.of(ENDED))),
                Arguments.of(
                        new SolveJob.Phase.Failed(SolveFailure.of(SolveFailureReason.OVERRAN), Optional.empty(), ENDED),
                        new SolveFailedDto(SolveFailedDto.KindEnum.FAILED, "OVERRAN", ContractTimes.of(ENDED))));
    }

    @ParameterizedTest
    @MethodSource("phasesWithTimes")
    void GivenAPhaseWithItsTimes_WhenItIsWritten_ThenEachTimeIsInItsOwnField(
            SolveJob.Phase phase, SolvePhaseDto written) {
        assertThat(SolveProgressMapper.toDto(phase)).isEqualTo(written);
    }

    @Test
    void GivenAProgress_WhenItIsWritten_ThenTheJobThePlanTheLimitAndBothTimesAreTheirOwn() {
        JobId job = JobId.of(PlanningFixtures.uuid(1));
        PlanId plan = PlanId.of(PlanningFixtures.uuid(2));
        SolveProgressView view = new SolveProgressView(
                job,
                plan,
                Lane.DAILY,
                SolverName.OR_TOOLS,
                SolveLimit.daily(Duration.ofSeconds(30)),
                REQUESTED,
                new SolveJob.Phase.BuildingMatrix(CLAIMED),
                AS_OF);

        assertThat(SolveProgressMapper.toDto(view))
                .isEqualTo(new SolveProgressDto(
                        job.value(),
                        plan.value(),
                        30,
                        ContractTimes.of(REQUESTED),
                        SolveProgressMapper.toDto(view.phase()),
                        ContractTimes.of(AS_OF)));
    }
}
