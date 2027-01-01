package com.dispatchflow.fleet.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.service.register.AddVehicle;
import com.dispatchflow.fleet.application.service.register.AddedVehicle;
import com.dispatchflow.fleet.application.service.register.ChangeVehicle;
import com.dispatchflow.fleet.application.service.register.ProposedVehicle;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.api.FleetVehiclesApi;
import com.dispatchflow.shared.adapter.in.web.model.AddVehicleRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.AddedVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.ChangeVehicleRequestDto;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's vehicles, the generated {@code FleetVehiclesApi}: its one controller
 * (ApplicationRules rule 22), so every vehicle operation of the {@code fleet-vehicles} tag lands
 * here. It registers a vehicle and changes its details (FR-05, FR-131, FR-198, BR-76). It maps the
 * contract's types to the use cases' and back, and decides nothing.
 *
 * <p>It builds only the IDs, which the contract fully checks. The name, the plate and the
 * capacities go to the use case as plain values in a {@link ProposedVehicle}, because the domain
 * can still refuse them (ADR-160 decision 8). The contract itself refuses a capacity of zero or
 * less.
 *
 * <p>The register's version travels as {@link FleetDepotController} says. {@link #addVehicle} takes
 * the {@code If-Match} as that version. When it is missing, the caller takes the register as never
 * stored: the call then sent {@code If-None-Match: *}, because {@code
 * PreconditionHeadersInterceptor} refuses a call that sends neither header or both. {@link
 * #changeVehicle} always takes the {@code If-Match}. Every successful answer sends the new version
 * as its {@code ETag}.
 *
 * <p>The client headers {@code X-App} and {@code X-App-Version} are read into the call's context by
 * the access interceptor (ADR-082), so the parameters go unused here.
 */
@RestController
class FleetVehicleController implements FleetVehiclesApi {

    private static final String VEHICLE_PATH = ClientApi.BASE_PATH + "/fleet/vehicles/{vehicleId}";
    private static final String QUOTE = "\"";

    private final AddVehicle addVehicle;
    private final ChangeVehicle changeVehicle;

    FleetVehicleController(AddVehicle addVehicle, ChangeVehicle changeVehicle) {
        this.addVehicle = addVehicle;
        this.changeVehicle = changeVehicle;
    }

    @Override
    public ResponseEntity<AddedVehicleDto> addVehicle(
            AddVehicleRequestDto addVehicleRequestDto,
            @Nullable String ifMatch,
            @Nullable String ifNoneMatch,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Optional<Version> expected = ifMatch == null ? Optional.empty() : Optional.of(parseVersion(ifMatch));
        AddedVehicle added = addVehicle.add(
                CurrentActor.get(),
                new ProposedVehicle(
                        addVehicleRequestDto.name(),
                        addVehicleRequestDto.plate(),
                        addVehicleRequestDto.capacityKg(),
                        addVehicleRequestDto.capacityLitres(),
                        DepotId.of(addVehicleRequestDto.startDepotId()),
                        DepotId.of(addVehicleRequestDto.endDepotId())),
                expected);
        return ResponseEntity.created(toVehicleUri(added.vehicle().value()))
                .eTag(toEntityTag(added.version()))
                .body(new AddedVehicleDto(added.vehicle().value()));
    }

    @Override
    public ResponseEntity<Void> changeVehicle(
            UUID vehicleId,
            String ifMatch,
            ChangeVehicleRequestDto changeVehicleRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = changeVehicle.change(
                CurrentActor.get(),
                VehicleId.of(vehicleId),
                new ProposedVehicle(
                        changeVehicleRequestDto.name(),
                        changeVehicleRequestDto.plate(),
                        changeVehicleRequestDto.capacityKg(),
                        changeVehicleRequestDto.capacityLitres(),
                        DepotId.of(changeVehicleRequestDto.startDepotId()),
                        DepotId.of(changeVehicleRequestDto.endDepotId())),
                parseVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    private static URI toVehicleUri(UUID vehicle) {
        return UriComponentsBuilder.fromPath(VEHICLE_PATH)
                .buildAndExpand(vehicle)
                .toUri();
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version parseVersion(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
