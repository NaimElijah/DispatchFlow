package com.dispatchflow.fleet.adapter.out.persistence;

import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import com.dispatchflow.fleet.application.port.out.RegisterView.DepotRow;
import com.dispatchflow.fleet.application.port.out.RegisterView.VehicleRow;
import com.dispatchflow.fleet.application.port.out.RosterView;
import com.dispatchflow.fleet.domain.register.FleetRegister;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.Version;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Fleet's read models over its own tables (ADR-178): {@link #register} reads the register's depots,
 * vehicles and version through {@link FleetRegisterRows}, each value selected by its path and
 * rebuilt through its own mapping (decision 4), so no aggregate is loaded and no column is mapped by
 * hand.
 *
 * <p>{@link #drivers} and {@link #roster} wait for #201 and #210, so they throw; only the register
 * read is built here.
 */
@Component
class JpaFleetViews implements FleetViews {

    private final FleetRegisterRows rows;

    JpaFleetViews(FleetRegisterRows rows) {
        this.rows = rows;
    }

    @Override
    public RegisterView register() {
        Optional<Version> version = rows.version(FleetRegister.KEY).map(Version::of);
        List<DepotRow> depots = rows.depots(FleetRegister.KEY).stream()
                .map(StoredDepotRow::toRow)
                .toList();
        List<VehicleRow> vehicles = rows.vehicles(FleetRegister.KEY).stream()
                .map(StoredVehicleRow::toRow)
                .toList();
        return new RegisterView(depots, vehicles, version);
    }

    /**
     * The driver records.
     *
     * <p>To Be Implemented.
     *
     * @return never
     * @throws UnsupportedOperationException always, until #201 builds the driver slice
     */
    @Override
    public List<DriverView> drivers() {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * One date's roster.
     *
     * <p>To Be Implemented.
     *
     * @param date the date
     * @return never
     * @throws UnsupportedOperationException always, until #210 builds the roster slice
     */
    @Override
    public RosterView roster(DeliveryDate date) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
