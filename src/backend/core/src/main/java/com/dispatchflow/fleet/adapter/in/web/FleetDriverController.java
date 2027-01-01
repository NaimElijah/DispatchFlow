package com.dispatchflow.fleet.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.service.FleetQueries;
import com.dispatchflow.fleet.application.service.driver.ChangeDriverDetails;
import com.dispatchflow.fleet.application.service.driver.ProposedDriver;
import com.dispatchflow.fleet.application.service.driver.RegisterDriver;
import com.dispatchflow.fleet.application.service.driver.RegisteredDriver;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.api.FleetDriversApi;
import com.dispatchflow.shared.adapter.in.web.model.ChangeDriverDetailsRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.DriverViewDto;
import com.dispatchflow.shared.adapter.in.web.model.DriversDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisterDriverRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.RegisteredDriverDto;
import com.dispatchflow.shared.adapter.in.web.model.ShiftHoursDto;
import com.dispatchflow.shared.adapter.in.web.model.ShiftHoursViewDto;
import com.dispatchflow.shared.adapter.in.web.model.UnlinkedDriverAccountDto;
import com.dispatchflow.shared.adapter.in.web.model.UnlinkedDriverAccountsDto;
import java.net.URI;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's drivers, the generated {@code FleetDriversApi}: its one controller
 * (ApplicationRules rule 22), so every operation of the {@code fleet-drivers} tag lands here. It
 * lists the drivers, and the active accounts with the Driver role that have no driver record yet,
 * registers a driver and changes their details (FR-06, FR-56, FR-132, FR-189, BR-76). It maps the
 * contract's types to the use cases' and back, and decides nothing.
 *
 * <p>It builds only the IDs and the times of day, which the contract fully checks. The name, the
 * phone and the shift, which the domain can still refuse, go to the use case as plain values in a
 * {@link ProposedDriver} (ADR-160 decision 8).
 *
 * <p>Each driver has a version of their own, a strong entity tag (ADR-057, ADR-157): a listed driver
 * carries it as {@code etag}, and a registration's or a change's answer as its {@code ETag}. The
 * client headers {@code X-App} and {@code X-App-Version} are read into the call's context by the
 * access interceptor (ADR-082), so the parameters go unused here.
 */
@RestController
class FleetDriverController implements FleetDriversApi {

    private static final String DRIVER_PATH = ClientApi.BASE_PATH + "/fleet/drivers/{accountId}";
    private static final DateTimeFormatter HOUR_AND_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final String QUOTE = "\"";

    private final RegisterDriver registerDriver;
    private final ChangeDriverDetails changeDriverDetails;
    private final FleetQueries fleetQueries;

    FleetDriverController(
            RegisterDriver registerDriver, ChangeDriverDetails changeDriverDetails, FleetQueries fleetQueries) {
        this.registerDriver = registerDriver;
        this.changeDriverDetails = changeDriverDetails;
        this.fleetQueries = fleetQueries;
    }

    @Override
    public ResponseEntity<DriversDto> listDrivers(@Nullable String xApp, @Nullable String xAppVersion) {
        return ResponseEntity.ok(new DriversDto(fleetQueries.listDrivers(CurrentActor.get()).stream()
                .map(FleetDriverController::toDriverDto)
                .toList()));
    }

    @Override
    public ResponseEntity<UnlinkedDriverAccountsDto> listUnlinkedDriverAccounts(
            @Nullable String xApp, @Nullable String xAppVersion) {
        return ResponseEntity.ok(
                new UnlinkedDriverAccountsDto(fleetQueries.listUnlinkedDriverAccounts(CurrentActor.get()).stream()
                        .map(account ->
                                new UnlinkedDriverAccountDto(account.account().value(), account.email()))
                        .toList()));
    }

    @Override
    public ResponseEntity<RegisteredDriverDto> registerDriver(
            RegisterDriverRequestDto registerDriverRequestDto, @Nullable String xApp, @Nullable String xAppVersion) {
        RegisteredDriver registered = registerDriver.register(
                CurrentActor.get(),
                AccountId.of(registerDriverRequestDto.accountId()),
                buildProposedDriver(
                        registerDriverRequestDto.name(),
                        registerDriverRequestDto.phone(),
                        registerDriverRequestDto.defaultShift(),
                        registerDriverRequestDto.defaultVehicleId()));
        UUID account = registered.account().value();
        return ResponseEntity.created(toDriverUri(account))
                .eTag(toEntityTag(registered.version()))
                .body(new RegisteredDriverDto(account));
    }

    @Override
    public ResponseEntity<Void> changeDriverDetails(
            UUID accountId,
            String ifMatch,
            ChangeDriverDetailsRequestDto changeDriverDetailsRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = changeDriverDetails.change(
                CurrentActor.get(),
                AccountId.of(accountId),
                buildProposedDriver(
                        changeDriverDetailsRequestDto.name(),
                        changeDriverDetailsRequestDto.phone(),
                        changeDriverDetailsRequestDto.defaultShift(),
                        changeDriverDetailsRequestDto.defaultVehicleId()),
                parseVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    private static ProposedDriver buildProposedDriver(String name, String phone, ShiftHoursDto shift, UUID vehicle) {
        return new ProposedDriver(
                name, phone, LocalTime.parse(shift.start()), LocalTime.parse(shift.end()), VehicleId.of(vehicle));
    }

    private static DriverViewDto toDriverDto(DriverView view) {
        return new DriverViewDto(
                view.driver().value(),
                view.contact().map(contact -> contact.name().value()).orElse(null),
                view.contact().map(contact -> contact.phone().e164()).orElse(null),
                new ShiftHoursViewDto(
                        HOUR_AND_MINUTE.format(view.defaultShift().start()),
                        HOUR_AND_MINUTE.format(view.defaultShift().end())),
                view.defaultVehicle().value(),
                view.status() instanceof DriverStatus.Active,
                toEntityTag(view.version()));
    }

    private static URI toDriverUri(UUID account) {
        return UriComponentsBuilder.fromPath(DRIVER_PATH)
                .buildAndExpand(account)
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
