package com.dispatchflow.fleet.adapter.in.web;

import com.dispatchflow.access.application.api.CurrentActor;
import com.dispatchflow.fleet.application.service.register.AddDepot;
import com.dispatchflow.fleet.application.service.register.AddedDepot;
import com.dispatchflow.fleet.application.service.register.ChangeDepot;
import com.dispatchflow.fleet.application.service.register.ChangeDepotHours;
import com.dispatchflow.fleet.application.service.register.ProposedDepotHours;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.dispatchflow.shared.adapter.in.web.api.FleetDepotsApi;
import com.dispatchflow.shared.adapter.in.web.model.AddDepotRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.AddedDepotDto;
import com.dispatchflow.shared.adapter.in.web.model.ChangeDepotHoursRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.ChangeDepotRequestDto;
import com.dispatchflow.shared.adapter.in.web.model.DepotHoursDto;
import com.dispatchflow.shared.adapter.in.web.model.DepotLocationDto;
import java.net.URI;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Serves the company's depots, the generated {@code FleetDepotsApi}: its one controller
 * (ApplicationRules rule 22), so every depot operation of the {@code fleet-depots} tag lands here.
 * It adds a depot and changes its details or its opening hours (FR-04, FR-129, FR-197, BR-76). It
 * maps the contract's types to the use cases' and back, and decides nothing.
 *
 * <p>It builds only values the contract fully checks. The latitude and longitude are bounded to the
 * kernel's own ranges, so the {@code GeoPoint} built here is never refused (ADR-160 decision 8); the
 * name and the hours, which only the domain can refuse, go to the use case as plain values, which it
 * turns into a {@code DepotName} and a {@code DepotHours} in its recorded attempt.
 *
 * <p>The register's version travels as a strong entity tag, {@code "<version>"} (ADR-057, ADR-157).
 * Adding sends {@code If-None-Match: *} before the register exists and {@code If-Match} after; a
 * call that sends neither header, or both, is refused with 400 before this handler is reached, by
 * {@code PreconditionHeadersInterceptor} in {@code web.security}, so {@link #addDepot} takes the
 * {@code If-None-Match: *} as the first save or the {@code If-Match} as the version; the two changes
 * always send {@code If-Match}. Every answer sends the register's new version
 * as its {@code ETag}. The client headers {@code X-App} and {@code X-App-Version} are read into the
 * call's context by the access interceptor (ADR-082), so the parameters go unused here.
 */
@RestController
class FleetDepotController implements FleetDepotsApi {

    private static final String DEPOT_PATH = ClientApi.BASE_PATH + "/fleet/depots/{depotId}";
    private static final String QUOTE = "\"";

    private final AddDepot addDepot;
    private final ChangeDepot changeDepot;
    private final ChangeDepotHours changeDepotHours;

    FleetDepotController(AddDepot addDepot, ChangeDepot changeDepot, ChangeDepotHours changeDepotHours) {
        this.addDepot = addDepot;
        this.changeDepot = changeDepot;
        this.changeDepotHours = changeDepotHours;
    }

    @Override
    public ResponseEntity<AddedDepotDto> addDepot(
            AddDepotRequestDto addDepotRequestDto,
            @Nullable String ifMatch,
            @Nullable String ifNoneMatch,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Optional<Version> expected = ifMatch == null ? Optional.empty() : Optional.of(parseVersion(ifMatch));
        AddedDepot added = addDepot.add(
                CurrentActor.get(),
                addDepotRequestDto.name(),
                toGeoPoint(addDepotRequestDto.location()),
                toProposedHours(addDepotRequestDto.hours()),
                expected);
        return ResponseEntity.created(toDepotUri(added.depot().value()))
                .eTag(toEntityTag(added.version()))
                .body(new AddedDepotDto(added.depot().value()));
    }

    @Override
    public ResponseEntity<Void> changeDepot(
            UUID depotId,
            String ifMatch,
            ChangeDepotRequestDto changeDepotRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = changeDepot.change(
                CurrentActor.get(),
                DepotId.of(depotId),
                changeDepotRequestDto.name(),
                toGeoPoint(changeDepotRequestDto.location()),
                parseVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    @Override
    public ResponseEntity<Void> changeDepotHours(
            UUID depotId,
            String ifMatch,
            ChangeDepotHoursRequestDto changeDepotHoursRequestDto,
            @Nullable String xApp,
            @Nullable String xAppVersion) {
        Version version = changeDepotHours.change(
                CurrentActor.get(),
                DepotId.of(depotId),
                toProposedHours(changeDepotHoursRequestDto.hours()),
                parseVersion(ifMatch));
        return ResponseEntity.noContent().eTag(toEntityTag(version)).build();
    }

    private static Optional<GeoPoint> toGeoPoint(@Nullable DepotLocationDto location) {
        return Optional.ofNullable(location).map(point -> GeoPoint.of(point.latitude(), point.longitude()));
    }

    private static Optional<ProposedDepotHours> toProposedHours(@Nullable DepotHoursDto hours) {
        return Optional.ofNullable(hours)
                .map(it -> new ProposedDepotHours(LocalTime.parse(it.opens()), LocalTime.parse(it.closes())));
    }

    private static URI toDepotUri(UUID depot) {
        return UriComponentsBuilder.fromPath(DEPOT_PATH).buildAndExpand(depot).toUri();
    }

    private static String toEntityTag(Version version) {
        return QUOTE + version.value() + QUOTE;
    }

    /** The version an {@code If-Match} names, its form already checked by the contract's pattern. */
    private static Version parseVersion(String ifMatch) {
        return Version.of(Long.parseLong(ifMatch.substring(1, ifMatch.length() - 1)));
    }
}
