package com.dispatchflow.fleet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.FleetRegisterRepository;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.domain.PlanUses;
import com.dispatchflow.fleet.domain.register.Capacity;
import com.dispatchflow.fleet.domain.register.DepotHours;
import com.dispatchflow.fleet.domain.register.DepotName;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.fleet.domain.register.Plate;
import com.dispatchflow.fleet.domain.register.VehicleDetails;
import com.dispatchflow.fleet.domain.register.VehicleName;
import com.dispatchflow.shared.DepotId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.Volume;
import com.dispatchflow.shared.Weight;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link JpaFleetViews#getFleetRegister} against PostgreSQL (ADR-178): the register's depots and
 * vehicles, selected by path, come back in the order they were added whatever their IDs sort as,
 * each whole with its location, hours, capacity and active flag, and a damaged row is a {@code
 * StoredStateInvalid} incident.
 *
 * <p>There is one register for the whole database, and this class and the controller ITs write it,
 * so each test starts by deleting it.
 */
@IntegrationTest
class FleetViewsPersistenceIT {

    private static final Instant RETIRED_AT = Instant.parse("2027-06-01T08:00:00Z");
    private static final LocalDate RETIRED_ON = LocalDate.of(2027, 6, 1);
    // IDs whose order is the reverse of the add order, so a read in ID order would fail.
    private static final DepotId FIRST = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000bb"));
    private static final DepotId SECOND = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000aa"));
    private static final DepotId RETIRED = DepotId.of(UUID.fromString("0190a5e2-0000-7000-8000-0000000000cc"));
    // VAN sorts after VAN2 by ID but is added first, so a read in ID order would reverse them.
    private static final VehicleId VAN = VehicleId.of(UUID.fromString("0190a5e2-0000-7000-9000-0000000000a1"));
    private static final VehicleId VAN2 = VehicleId.of(UUID.fromString("0190a5e2-0000-7000-9000-0000000000a0"));
    private static final VehicleId RETIRED_VAN = VehicleId.of(UUID.fromString("0190a5e2-0000-7000-9000-0000000000a9"));
    private static final GeoPoint POINT = GeoPoint.of(31.25, 34.79);
    private static final DepotHours DAY = DepotHours.of(LocalTime.of(6, 0), LocalTime.of(20, 0));
    private static final Capacity CAPACITY =
            Capacity.of(Weight.kilograms(new BigDecimal("812.50")), Volume.litres(new BigDecimal("6000.25")));

    @Autowired
    private FleetViews views;

    @Autowired
    private FleetRegisterRepository registers;

    @Autowired
    private Transactions transactions;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    void startWithNoRegister() {
        owner.sql("DELETE FROM fleet.vehicle").update();
        owner.sql("DELETE FROM fleet.depot").update();
        owner.sql("DELETE FROM fleet.fleet_register").update();
    }

    @Test
    void GivenDepotsAndVehiclesAddedOutOfIdOrder_WhenRead_ThenEachComesBackWholeInAddOrder() {
        changeStoredRegister(register -> {
            register.addDepot(FIRST, DepotName.of("North"), Optional.of(POINT), Optional.of(DAY));
            register.addDepot(SECOND, DepotName.of("South"), Optional.empty(), Optional.empty());
            register.addVehicle(
                    VAN, new VehicleDetails(VehicleName.of("Van 1"), Plate.of("P1"), CAPACITY, FIRST, SECOND));
            register.addVehicle(
                    VAN2, new VehicleDetails(VehicleName.of("Van 2"), Plate.of("P2"), CAPACITY, SECOND, FIRST));
        });

        RegisterView view = views.getFleetRegister();

        assertThat(view.version()).contains(Version.of(0));
        assertThat(view.depots())
                .containsExactly(
                        new DepotRow(FIRST, DepotName.of("North"), Optional.of(POINT), Optional.of(DAY), true),
                        new DepotRow(SECOND, DepotName.of("South"), Optional.empty(), Optional.empty(), true));
        assertThat(view.vehicles())
                .containsExactly(
                        new VehicleRow(
                                VAN,
                                new VehicleDetails(VehicleName.of("Van 1"), Plate.of("P1"), CAPACITY, FIRST, SECOND),
                                true),
                        new VehicleRow(
                                VAN2,
                                new VehicleDetails(VehicleName.of("Van 2"), Plate.of("P2"), CAPACITY, SECOND, FIRST),
                                true));
    }

    @Test
    void GivenARetiredVehicle_WhenRead_ThenItComesBackInactive() {
        changeStoredRegister(register -> {
            register.addDepot(FIRST, DepotName.of("North"), Optional.empty(), Optional.empty());
            register.addVehicle(
                    VAN, new VehicleDetails(VehicleName.of("Van 1"), Plate.of("P1"), CAPACITY, FIRST, FIRST));
            register.addVehicle(
                    RETIRED_VAN, new VehicleDetails(VehicleName.of("Old Van"), Plate.of("P9"), CAPACITY, FIRST, FIRST));
            register.retireVehicle(RETIRED_VAN, PlanUses.none(), RETIRED_ON, RETIRED_AT);
        });

        RegisterView view = views.getFleetRegister();

        assertThat(view.vehicles())
                .extracting(VehicleRow::vehicle, VehicleRow::isActive)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(VAN, true),
                        org.assertj.core.groups.Tuple.tuple(RETIRED_VAN, false));
    }

    @Test
    void GivenARetiredDepot_WhenRead_ThenItComesBackInactive() {
        changeStoredRegister(register -> {
            register.addDepot(FIRST, DepotName.of("North"), Optional.of(POINT), Optional.of(DAY));
            register.addDepot(RETIRED, DepotName.of("Old"), Optional.empty(), Optional.empty());
            register.retireDepot(RETIRED, PlanUses.none(), RETIRED_ON, RETIRED_AT);
        });

        RegisterView view = views.getFleetRegister();

        assertThat(view.depots())
                .extracting(DepotRow::depot, DepotRow::isActive)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FIRST, true),
                        org.assertj.core.groups.Tuple.tuple(RETIRED, false));
    }

    @Test
    void GivenAChangeBeforeTheRead_WhenRead_ThenTheVersionHasMoved() {
        changeStoredRegister(
                register -> register.addDepot(FIRST, DepotName.of("North"), Optional.empty(), Optional.empty()));
        changeStoredRegister(register -> register.changeDepot(FIRST, DepotName.of("North Renamed"), Optional.empty()));

        assertThat(views.getFleetRegister().version()).contains(Version.of(1));
    }

    @Test
    void GivenHoursThatCloseBeforeTheyOpen_WrittenThroughTheOwner_WhenRead_ThenStoredStateInvalid() {
        changeStoredRegister(
                register -> register.addDepot(FIRST, DepotName.of("North"), Optional.empty(), Optional.of(DAY)));
        owner.sql("UPDATE fleet.depot SET opens = TIME '20:00', closes = TIME '06:00' WHERE id = ?")
                .params(FIRST.value())
                .update();

        assertThatThrownBy(() -> views.getFleetRegister()).isInstanceOf(StoredStateInvalid.class);
    }

    private void changeStoredRegister(Consumer<FleetRegister> change) {
        transactions.inTransaction(() -> {
            FleetRegister register = registers.find().orElseGet(FleetRegister::empty);
            change.accept(register);
            if (register.savedVersion().isEmpty()) {
                registers.add(register);
            } else {
                registers.save(register);
            }
        });
    }
}
