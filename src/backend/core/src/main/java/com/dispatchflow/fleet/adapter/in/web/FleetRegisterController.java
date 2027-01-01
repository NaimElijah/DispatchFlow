package com.dispatchflow.fleet.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.api.FleetRegisterApi;
import com.dispatchflow.shared.adapter.in.web.model.DepotHoursViewDto;
import com.dispatchflow.shared.adapter.in.web.model.DepotLocationViewDto;
import com.dispatchflow.shared.adapter.in.web.model.DepotViewDto;
import com.dispatchflow.shared.adapter.in.web.model.FleetRegisterDto;
import com.dispatchflow.shared.adapter.in.web.model.VehicleViewDto;
import java.time.format.DateTimeFormatter;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the fleet register, the generated {@code FleetRegisterApi}: its one controller
 * (ApplicationRules rule 22), so the register read of the {@code fleet-register} tag lands here. It
 * reads every depot and vehicle, active or retired (FR-56, FR-193), and maps the view to the
 * contract's types.
 *
 * <p>The register's version travels as a strong entity tag, {@code "<version>"}, sent only once the
 * register has been stored (ADR-057, ADR-157). The client headers {@code X-App} and {@code
 * X-App-Version} are read into the call's context by the access interceptor (ADR-082), so the
 * parameters go unused here.
 */
@RestController
class FleetRegisterController implements FleetRegisterApi {

    private static final DateTimeFormatter HOUR_AND_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final String QUOTE = "\"";

    private final FleetQueries fleetQueries;

    FleetRegisterController(FleetQueries fleetQueries) {
        this.fleetQueries = fleetQueries;
    }

    @Override
    public ResponseEntity<FleetRegisterDto> getFleetRegister(@Nullable String xApp, @Nullable String xAppVersion) {
        RegisterView view = fleetQueries.getFleetRegister(CurrentActor.get());
        FleetRegisterDto body = new FleetRegisterDto(
                view.depots().stream().map(FleetRegisterController::toDepotDto).toList(),
                view.vehicles().stream()
                        .map(FleetRegisterController::toVehicleDto)
                        .toList());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (view.version().isPresent()) {
            response = response.eTag(toEntityTag(view.version().get()));
        }
        return response.body(body);
    }

    private static DepotViewDto toDepotDto(DepotRow row) {
        return new DepotViewDto(
                row.depot().value(),
                row.name().value(),
                row.location()
                        .map(point -> new DepotLocationViewDto(point.latitude(), point.longitude()))
                        .orElse(null),
                row.hours()
                        .map(hours -> new DepotHoursViewDto(
                                HOUR_AND_MINUTE.format(hours.opens()), HOUR_AND_MINUTE.format(hours.closes())))
                        .orElse(null),
                row.isActive());
    }

    private static VehicleViewDto toVehicleDto(VehicleRow row) {
        VehicleDetails details = row.details();
        return new VehicleViewDto(
                row.vehicle().value(),
                details.name().value(),
                details.plate().value(),
                details.capacity().weight().kilograms(),
                details.capacity().volume().litres(),
                details.startDepot().value(),
                details.endDepot().value(),
                row.isActive());
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }
}
