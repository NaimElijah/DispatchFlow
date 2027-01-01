package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.planning.application.port.out.SolveProgressView;
import com.dispatchflow.planning.domain.plan.SolveJob;
import com.dispatchflow.shared.adapter.in.web.model.SolveBuildingMatrixDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveFailedDto;
import com.dispatchflow.shared.adapter.in.web.model.SolvePhaseDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveProgressDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveQueuedDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveRunningDto;
import com.dispatchflow.shared.adapter.in.web.model.SolveSucceededDto;

/**
 * Writes Planning's view of a solve's progress as the contract's type. It names each {@code kind}
 * itself, as {@link PlanMapper} does (ADR-155 decision 2). Of a failed job it gives the reason and
 * when it ended. The violations and the search's stats stay stored with the job, and are not
 * served.
 */
final class SolveProgressMapper {

    private SolveProgressMapper() {}

    static SolveProgressDto toDto(SolveProgressView view) {
        return new SolveProgressDto(
                view.job().value(),
                view.plan().value(),
                Math.toIntExact(view.limit().duration().toSeconds()),
                ContractTimes.of(view.requestedAt()),
                toDto(view.phase()),
                ContractTimes.of(view.asOf()));
    }

    static SolvePhaseDto toDto(SolveJob.Phase phase) {
        return switch (phase) {
            case SolveJob.Phase.Queued queued -> new SolveQueuedDto(SolveQueuedDto.KindEnum.QUEUED);
            case SolveJob.Phase.BuildingMatrix building ->
                new SolveBuildingMatrixDto(
                        SolveBuildingMatrixDto.KindEnum.BUILDING_MATRIX, ContractTimes.of(building.claimedAt()));
            case SolveJob.Phase.Running running ->
                new SolveRunningDto(
                        SolveRunningDto.KindEnum.RUNNING,
                        ContractTimes.of(running.claimedAt()),
                        ContractTimes.of(running.searchStartedAt()));
            case SolveJob.Phase.Succeeded succeeded ->
                new SolveSucceededDto(
                        SolveSucceededDto.KindEnum.SUCCEEDED,
                        ContractTimes.of(succeeded.claimedAt()),
                        ContractTimes.of(succeeded.searchStartedAt()),
                        ContractTimes.of(succeeded.endedAt()));
            case SolveJob.Phase.Failed failed ->
                new SolveFailedDto(
                        SolveFailedDto.KindEnum.FAILED,
                        failed.failure().reason().name(),
                        ContractTimes.of(failed.endedAt()));
        };
    }
}
