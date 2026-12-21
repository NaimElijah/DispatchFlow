package com.dispatchflow.fleet.application.service;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.application.port.out.RegisterView;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The register and drivers screens' queries (FR-56, FR-132, FR-193): every depot, vehicle and
 * driver record, active or retired. A retired record is shown so it can be read, and is not offered
 * for new plans (FR-193).
 *
 * <p>{@link #register} is built; {@link #drivers} waits for #201.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class FleetQueries {

    private final FleetViews views;

    /**
     * Creates the query class.
     *
     * @param views the read models Fleet's screens read
     */
    public FleetQueries(FleetViews views) {
        this.views = views;
    }

    /**
     * The fleet register (FR-56, FR-193).
     *
     * @param actor the signed-in user acting
     * @return every depot and vehicle, with the register's version once it is stored
     */
    public RegisterView register(Actor actor) {
        return views.register();
    }

    /**
     * The driver records.
     *
     * <p>To Be Implemented.
     *
     * @param actor the signed-in user acting
     * @return every driver record
     */
    public List<DriverView> drivers(Actor actor) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
