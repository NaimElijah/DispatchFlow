package com.dispatchflow.fleet.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.api.DriverStatusFact;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.application.service.roster.AssignVehicle;
import com.dispatchflow.fleet.application.service.roster.ChangeShift;
import com.dispatchflow.fleet.application.service.roster.FillDayRoster;
import com.dispatchflow.fleet.application.service.roster.FilledRoster;
import com.dispatchflow.fleet.application.service.roster.RosterQueries;
import com.dispatchflow.fleet.application.service.roster.UnassignVehicle;
import com.dispatchflow.fleet.domain.roster.Availability;
import com.dispatchflow.fleet.domain.roster.RosterEntry;
import com.dispatchflow.fleet.domain.roster.RosterVehicle;
import com.dispatchflow.fleet.domain.roster.SkippedDriver;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import com.dispatchflow.shared.adapter.in.web.api.FleetRostersApi;
import com.dispatchflow.shared.adapter.in.web.model.AssignVehicleRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.DayRosterDto;
import com.dispatchflow.shared.adapter.in.web.model.FilledRosterDto;
import com.dispatchflow.shared.adapter.in.web.model.RosterEntryViewDto;
import com.dispatchflow.shared.adapter.in.web.model.RosterNoVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.RosterVehicleAssignedDto;
import com.dispatchflow.shared.adapter.in.web.model.RosterVehicleDto;
import com.dispatchflow.shared.adapter.in.web.model.RosterVehicleNotSetDto;
import com.dispatchflow.shared.adapter.in.web.model.ShiftHoursDto;
import com.dispatchflow.shared.adapter.in.web.model.ShiftHoursViewDto;
import com.dispatchflow.shared.adapter.in.web.model.SkippedDriverDto;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves a date's roster, the generated {@code FleetRostersApi}: its one controller (ApplicationRules
 * rule 22), so every operation of the {@code fleet-rosters} tag lands here. It reads the roster,
 * fills it from the drivers' defaults, sets a driver's shift, and gives or takes a driver's vehicle
 * (FR-54, FR-189, FR-190, BR-76). It maps the contract's types to the use cases' and back,
 * and decides nothing.
 *
 * <p>It builds only the IDs and the times of day, which the contract fully checks. The date and the
 * shift, which the domain can still refuse, go to the use case plain (ADR-160 decision 8).
 *
 * <p>The roster's version travels as a strong entity tag, {@code "<version>"}, sent only once the
 * date's roster has been stored (ADR-057, ADR-157). A change sends {@code If-None-Match: *} before
 * the roster exists and {@code If-Match} after; a call that sends neither header, or both, is
 * refused with 400 before this handler is reached, by {@code PreconditionHeadersInterceptor} in
 * {@code web.security}, so each change takes the {@code If-None-Match: *} as a first save or the
 * {@code If-Match} as the version. A fill sends neither (ADR-121 decision 4). The client headers
 * {@code X-App} and {@code X-App-Version} are read into the call's context by the access interceptor
 * (ADR-082), so the parameters go unused here.
 */
@RestController
class FleetRosterController implements FleetRostersApi {

    private static final DateTimeFormatter HOUR_AND_MINUTE = DateTimeFormatter.ofPattern("HH:mm");
    private static final String QUOTE = "\"";

    private final RosterQueries rosterQueries;
    private final FillDayRoster fillDayRoster;
    private final ChangeShift changeShift;
    private final AssignVehicle assignVehicle;
    private final UnassignVehicle unassignVehicle;

    FleetRosterController(
            RosterQueries rosterQueries,
            FillDayRoster fillDayRoster,
            ChangeShift changeShift,
            AssignVehicle assignVehicle,
            UnassignVehicle unassignVehicle) {
        this.rosterQueries = rosterQueries;
        this.fillDayRoster = fillDayRoster;
        this.changeShift = changeShift;
        this.assignVehicle = assignVehicle;
        this.unassignVehicle = unassignVehicle;
    }

    @Override
    public ResponseEntity<DayRosterDto> getDayRoster(
            LocalDate date, @Nullable String xApp, @Nullable String xAppVersion) {
        RosterView view = rosterQueries.getRoster(CurrentActor.get(), date);
        DayRosterDto body = new DayRosterDto(
                view.date().value(),
                view.entries().stream().map(FleetRosterController::toEntryDto).toList(),
                view.unavailableVehicles().stream().map(VehicleId::value).toList());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (view.version().isPresent()) {
            response = response.eTag(toEntityTag(view.version().get()));
        }
        return response.body(body);
    }

    @Override
    public ResponseEntity<FilledRosterDto> fillDayRoster(
            LocalDate date, @Nullable String xApp, @Nullable String xAppVersion) {
        FilledRoster filled = fillDayRoster.fill(CurrentActor.get(), date);
        FilledRosterDto body = new FilledRosterDto(
                filled.fillResult().filledDrivers().stream()
                        .map(AccountId::value)
                        .toList(),
                filled.fillResult().skippedDrivers().stream()
                        .map(FleetRosterController::toSkippedDriverDto)
                        .toList());
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (filled.version().isPresent()) {
            response = response.eTag(toEntityTag(filled.version().get()));
        }
        return response.body(body);
    }

    @Override
    public ResponseEntity<Void> changeShift(
            LocalDate date,
            UUID accountId,
            ShiftHoursDto shiftHoursDto,
            @Nullable String ifMatch,
            @Nullable String ifNoneMatch,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = changeShift.change(
                CurrentActor.get(),
                date,
                AccountId.of(accountId),
                LocalTime.parse(shiftHoursDto.start()),
                LocalTime.parse(shiftHoursDto.end()),
                parseExpectedVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    @Override
    public ResponseEntity<Void> assignVehicle(
            LocalDate date,
            UUID accountId,
            AssignVehicleRequestDto assignVehicleRequestDto,
            @Nullable String ifMatch,
            @Nullable String ifNoneMatch,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = assignVehicle.assign(
                CurrentActor.get(),
                date,
                AccountId.of(accountId),
                VehicleId.of(assignVehicleRequestDto.vehicleId()),
                parseExpectedVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    @Override
    public ResponseEntity<Void> unassignVehicle(
            LocalDate date,
            UUID accountId,
            @Nullable String ifMatch,
            @Nullable String ifNoneMatch,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = unassignVehicle.unassign(
                CurrentActor.get(), date, AccountId.of(accountId), parseExpectedVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    private static RosterEntryViewDto toEntryDto(RosterView.Line line) {
        RosterEntry entry = line.entry();
        return new RosterEntryViewDto(
                entry.driver().value(),
                new ShiftHoursViewDto(
                        HOUR_AND_MINUTE.format(entry.shift().hours().start()),
                        HOUR_AND_MINUTE.format(entry.shift().hours().end())),
                toVehicleDto(entry.vehicle()),
                entry.availability() == Availability.AVAILABLE,
                toStatusDto(line.status()));
    }

    /** A driver's vehicle on the date, with its {@code kind} (ADR-155 decision 2). */
    static RosterVehicleDto toVehicleDto(RosterVehicle vehicle) {
        return switch (vehicle) {
            case RosterVehicle.NotSet notSet -> new RosterVehicleNotSetDto(RosterVehicleNotSetDto.KindEnum.NOT_SET);
            case RosterVehicle.NoVehicle noVehicle -> new RosterNoVehicleDto(RosterNoVehicleDto.KindEnum.NO_VEHICLE);
            case RosterVehicle.Assigned assigned ->
                new RosterVehicleAssignedDto(
                        RosterVehicleAssignedDto.KindEnum.ASSIGNED,
                        assigned.vehicle().value());
        };
    }

    /**
     * A driver's status as the contract names it. The switch has no default, so a status added to
     * {@code DriverStatusFact} stops the build here.
     */
    private static RosterEntryViewDto.StatusEnum toStatusDto(DriverStatusFact status) {
        return switch (status) {
            case ACTIVE -> RosterEntryViewDto.StatusEnum.ACTIVE;
            case NOT_A_DRIVER -> RosterEntryViewDto.StatusEnum.NOT_A_DRIVER;
            case RETIRED -> RosterEntryViewDto.StatusEnum.RETIRED;
            case ANONYMIZED -> RosterEntryViewDto.StatusEnum.ANONYMIZED;
        };
    }

    private static SkippedDriverDto toSkippedDriverDto(SkippedDriver skipped) {
        ProblemItem refusal = ProblemItem.ofRefusal(skipped.reason());
        return new SkippedDriverDto(skipped.driver().value(), refusal.code(), refusal.params());
    }

    /** The version an {@code If-Match} names, or empty for the {@code If-None-Match: *} of a first save. */
    private static Optional<Version> parseExpectedVersion(@Nullable String ifMatch) {
        return ifMatch == null ? Optional.empty() : Optional.of(parseVersion(ifMatch));
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version parseVersion(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
