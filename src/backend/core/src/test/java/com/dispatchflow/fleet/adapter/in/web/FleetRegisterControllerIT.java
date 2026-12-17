package com.dispatchflow.fleet.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.domain.register.Capacity;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.Plate;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.register.VehicleName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Reading the fleet register through the generated {@code FleetRegisterApi}, as the stand-in
 * Dispatcher, against PostgreSQL (#195, ADR-178): the register's depots and vehicles rebuilt from
 * their rows without loading the aggregate, and its version as the {@code ETag}.
 *
 * <p>There is one fleet register for the whole database, so each test starts by deleting it, and the
 * seed is committed.
 */
@IntegrationTest
class FleetRegisterControllerIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7265_6761L;

    private static final String APPS_ACCEPT =
            MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private static final String NO_STORE_NO_TRANSFORM = "no-store, no-transform";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private Transactions transactions;

    @Autowired
    private FleetRegisterRepository registers;

    @BeforeEach
    void startWithNoRegister() {
        owner.sql("DELETE FROM fleet.vehicle").update();
        owner.sql("DELETE FROM fleet.depot").update();
        owner.sql("DELETE FROM fleet.fleet_register").update();
    }

    @Test
    void GivenNoRegister_WhenTheRegisterViewIsRead_ThenItIsEmptyWithNoVersion() {
        MvcTestResult result = get();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.CACHE_CONTROL, NO_STORE_NO_TRANSFORM);
        assertThat(result.getResponse().getHeader(HttpHeaders.ETAG)).isNull();
        assertThat(this.<List<Object>>read(result, "$.depots")).isEmpty();
        assertThat(this.<List<Object>>read(result, "$.vehicles")).isEmpty();
    }

    @Test
    void GivenARegisterWithDepotsAndVehicles_WhenTheRegisterViewIsRead_ThenEachComesWithTheVersion() {
        DepotId depot = DepotId.of(new UUID(KEY_PREFIX, 1));
        VehicleId vehicle = VehicleId.of(new UUID(KEY_PREFIX, 2));
        transactions.inTransaction(() -> {
            FleetRegister register = FleetRegister.empty();
            register.addDepot(
                    depot,
                    DepotName.of("North"),
                    Optional.of(GeoPoint.of(31.25, 34.79)),
                    Optional.of(DepotHours.of(LocalTime.of(6, 0), LocalTime.of(20, 0))));
            register.addVehicle(
                    vehicle,
                    new VehicleDetails(
                            VehicleName.of("Van 1"),
                            Plate.of("P1"),
                            Capacity.of(Weight.kilograms(new BigDecimal("800")), Volume.litres(new BigDecimal("6000"))),
                            depot,
                            depot));
            registers.add(register);
        });

        MvcTestResult result = get();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).headers().hasValue(HttpHeaders.ETAG, "\"0\"");
        assertThat(this.<String>read(result, "$.depots[0].depotId"))
                .isEqualTo(depot.value().toString());
        assertThat(this.<String>read(result, "$.depots[0].name")).isEqualTo("North");
        assertThat(this.<Double>read(result, "$.depots[0].latitude")).isEqualTo(31.25);
        assertThat(this.<String>read(result, "$.depots[0].hours.opens")).isEqualTo("06:00");
        assertThat(this.<Boolean>read(result, "$.depots[0].active")).isTrue();
        assertThat(this.<String>read(result, "$.vehicles[0].vehicleId"))
                .isEqualTo(vehicle.value().toString());
        assertThat(this.<String>read(result, "$.vehicles[0].name")).isEqualTo("Van 1");
        assertThat(this.<String>read(result, "$.vehicles[0].startDepotId"))
                .isEqualTo(depot.value().toString());
        assertThat(this.<Boolean>read(result, "$.vehicles[0].active")).isTrue();
    }

    private MvcTestResult get() {
        return mvc.get()
                .uri("/api/v1/fleet/register")
                .accept(MediaType.parseMediaTypes(APPS_ACCEPT).toArray(MediaType[]::new))
                .exchange();
    }

    /** One value of an answer's JSON body. */
    private <T> T read(MvcTestResult result, String path) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), path);
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }
}
