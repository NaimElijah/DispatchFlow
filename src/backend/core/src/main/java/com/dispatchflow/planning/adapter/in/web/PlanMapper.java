package com.dispatchflow.planning.adapter.in.web;

import com.dispatchflow.planning.application.port.out.DatePlansView;
import com.dispatchflow.planning.application.port.out.PlanWorkspaceView;
import com.dispatchflow.planning.application.port.out.RouteView;
import com.dispatchflow.planning.domain.PinTarget;
import com.dispatchflow.planning.domain.drop.DropReason;
import com.dispatchflow.planning.domain.drop.DroppedOrder;
import com.dispatchflow.planning.domain.drop.ExcludedVehicle;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.shared.adapter.in.web.model.DatePlanDto;
import com.dispatchflow.shared.adapter.in.web.model.DatePlansDto;
import com.dispatchflow.shared.adapter.in.web.model.DropCapacityDto;
import com.dispatchflow.shared.adapter.in.web.model.DropDepotHoursDto;
import com.dispatchflow.shared.adapter.in.web.model.DropDisplacedDto;
import com.dispatchflow.shared.adapter.in.web.model.DropMissingLocationDto;
import com.dispatchflow.shared.adapter.in.web.model.DropNoVehicleAvailableDto;
import com.dispatchflow.shared.adapter.in.web.model.DropPinNotHonouredDto;
import com.dispatchflow.shared.adapter.in.web.model.DropReasonDto;
import com.dispatchflow.shared.adapter.in.web.model.DropRemovedByDispatcherDto;
import com.dispatchflow.shared.adapter.in.web.model.DropShiftDto;
import com.dispatchflow.shared.adapter.in.web.model.DropTimeWindowDto;
import com.dispatchflow.shared.adapter.in.web.model.DropUnreachableLocationDto;
import com.dispatchflow.shared.adapter.in.web.model.DropVehicleLimitDto;
import com.dispatchflow.shared.adapter.in.web.model.DroppedOrderDto;
import com.dispatchflow.shared.adapter.in.web.model.ExcludedVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.PinTargetDto;
import com.dispatchflow.shared.adapter.in.web.model.PinToDriverDto;
import com.dispatchflow.shared.adapter.in.web.model.PinToVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanAbandonedDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanCancelledDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanCompletedDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanDraftDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanPublishedDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanReadyDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanSolvingDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanStatusDto;
import com.dispatchflow.shared.adapter.in.web.model.PlanWorkspaceDto;
import com.dispatchflow.shared.adapter.in.web.model.RouteDto;
import com.dispatchflow.shared.adapter.in.web.model.RuleCheckDto;
import com.dispatchflow.shared.adapter.in.web.model.StopDto;
import java.util.Optional;

/**
 * Writes Planning's views of a date's plans and of one plan as the contract's types. It names each
 * {@code kind} itself, so renaming a domain record changes no answer, and a test holds each to its
 * record's {@code DomainError.codeOf} (ADR-155 decision 2). It gives the Alpha's fields only: a view's
 * pins, violations, locks and undo counts are not in the contract yet. Of the violations and checks it
 * gives only what they come to, the {@code ruleCheck}.
 */
final class PlanMapper {

    private PlanMapper() {}

    static DatePlansDto toDto(DatePlansView view) {
        return new DatePlansDto(
                view.date().value(),
                view.plans().stream()
                        .map(plan -> new DatePlanDto(
                                plan.plan().value(), toDto(plan.status()), ContractTimes.of(plan.openedAt())))
                        .toList());
    }

    static PlanWorkspaceDto toDto(PlanWorkspaceView view) {
        return new PlanWorkspaceDto(
                view.plan().value(),
                view.date().value(),
                toDto(view.status()),
                view.routes().stream().map(PlanMapper::toDto).toList(),
                view.dropped().stream().map(PlanMapper::toDto).toList(),
                view.excludedVehicles().stream().map(PlanMapper::toDto).toList(),
                view.ruleCheck().map(PlanMapper::toDto).orElse(null));
    }

    static RuleCheckDto toDto(PlanWorkspaceView.RuleCheck check) {
        return switch (check) {
            case EVERY_RULE_KEPT -> RuleCheckDto.EVERY_RULE_KEPT;
            case RULES_BROKEN -> RuleCheckDto.RULES_BROKEN;
            case NOT_YET_CHECKED -> RuleCheckDto.NOT_YET_CHECKED;
        };
    }

    static PlanStatusDto toDto(Plan.Status status) {
        return switch (status) {
            case Plan.Status.Draft draft -> new PlanDraftDto(PlanDraftDto.KindEnum.DRAFT);
            case Plan.Status.Solving solving ->
                new PlanSolvingDto(
                        PlanSolvingDto.KindEnum.SOLVING, solving.pending().job().value());
            case Plan.Status.Ready ready -> new PlanReadyDto(PlanReadyDto.KindEnum.READY);
            case Plan.Status.Published published -> new PlanPublishedDto(PlanPublishedDto.KindEnum.PUBLISHED);
            case Plan.Status.Completed completed -> new PlanCompletedDto(PlanCompletedDto.KindEnum.COMPLETED);
            case Plan.Status.Cancelled cancelled -> new PlanCancelledDto(PlanCancelledDto.KindEnum.CANCELLED);
            case Plan.Status.Abandoned abandoned -> new PlanAbandonedDto(PlanAbandonedDto.KindEnum.ABANDONED);
        };
    }

    static DropReasonDto toDto(DropReason reason) {
        return switch (reason) {
            case DropReason.MissingLocation missing ->
                new DropMissingLocationDto(DropMissingLocationDto.KindEnum.MISSING_LOCATION);
            case DropReason.NoVehicleAvailable none ->
                new DropNoVehicleAvailableDto(DropNoVehicleAvailableDto.KindEnum.NO_VEHICLE_AVAILABLE);
            case DropReason.UnreachableLocation unreachable ->
                new DropUnreachableLocationDto(DropUnreachableLocationDto.KindEnum.UNREACHABLE_LOCATION);
            case DropReason.RemovedByDispatcher removed ->
                new DropRemovedByDispatcherDto(DropRemovedByDispatcherDto.KindEnum.REMOVED_BY_DISPATCHER);
            case DropReason.PinNotHonoured pinned ->
                new DropPinNotHonouredDto(
                        DropPinNotHonouredDto.KindEnum.PIN_NOT_HONOURED,
                        toDto(pinned.pin()),
                        pinned.targetDrivesNoRoute());
            case DropReason.Capacity capacity ->
                new DropCapacityDto(
                        DropCapacityDto.KindEnum.CAPACITY,
                        capacity.weight().kilograms(),
                        capacity.volume().litres(),
                        capacity.largestWeightCapacity().kilograms(),
                        capacity.largestVolumeCapacity().litres());
            case DropReason.TimeWindow window ->
                new DropTimeWindowDto(
                        DropTimeWindowDto.KindEnum.TIME_WINDOW,
                        ContractTimes.of(window.windowEnd()),
                        ContractTimes.of(window.earliestArrival()));
            case DropReason.Shift shift ->
                new DropShiftDto(
                        DropShiftDto.KindEnum.SHIFT,
                        ContractTimes.of(shift.latestReturn()),
                        ContractTimes.of(shift.earliestReturn()));
            case DropReason.DepotHours hours ->
                new DropDepotHoursDto(
                        DropDepotHoursDto.KindEnum.DEPOT_HOURS,
                        ContractTimes.of(hours.depotCloses()),
                        ContractTimes.of(hours.earliestReturn()));
            case DropReason.VehicleLimit limit -> new DropVehicleLimitDto(DropVehicleLimitDto.KindEnum.VEHICLE_LIMIT);
            case DropReason.Displaced displaced -> new DropDisplacedDto(DropDisplacedDto.KindEnum.DISPLACED);
        };
    }

    static PinTargetDto toDto(PinTarget target) {
        return switch (target) {
            case PinTarget.ToVehicle toVehicle ->
                new PinToVehicleDto(
                        PinToVehicleDto.KindEnum.TO_VEHICLE, toVehicle.vehicle().value());
            case PinTarget.ToDriver toDriver ->
                new PinToDriverDto(
                        PinToDriverDto.KindEnum.TO_DRIVER, toDriver.driver().value());
        };
    }

    private static RouteDto toDto(RouteView route) {
        Optional<RouteView.Travel> travel = route.travel();
        return new RouteDto(
                route.route().value(),
                route.index().value(),
                route.vehicle().value(),
                route.driver().value(),
                route.withdrawal().isPresent(),
                route.times().map(times -> ContractTimes.of(times.leavesAt())).orElse(null),
                route.times().map(times -> ContractTimes.of(times.returnsAt())).orElse(null),
                travel.map(RouteView.Travel::metres).orElse(null),
                travel.map(sum -> sum.driving().toSeconds()).orElse(null),
                route.stops().stream().map(PlanMapper::toDto).toList());
    }

    private static StopDto toDto(RouteView.Stop stop) {
        return new StopDto(
                stop.stop().value(),
                stop.order().value(),
                stop.attempt().number(),
                stop.stopPlan()
                        .map(planned -> ContractTimes.of(planned.times().arrival()))
                        .orElse(null));
    }

    private static DroppedOrderDto toDto(DroppedOrder drop) {
        return new DroppedOrderDto(drop.order().value(), drop.attempt().number(), toDto(drop.reason()));
    }

    private static ExcludedVehicleDto toDto(ExcludedVehicle excluded) {
        return new ExcludedVehicleDto(
                excluded.vehicle().value(), excluded.cause().name());
    }
}
