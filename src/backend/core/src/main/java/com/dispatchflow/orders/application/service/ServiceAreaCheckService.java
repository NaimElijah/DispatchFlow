package com.dispatchflow.orders.application.service;

import com.dispatchflow.orders.application.api.ServiceAreaCheck;
import com.dispatchflow.orders.application.port.out.ServiceAreas;
import com.dispatchflow.shared.GeoPoint;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customers &amp; Orders' implementation of {@link ServiceAreaCheck}: it asks the current {@code
 * ServiceArea} whether it contains a point, so that, once re-optimization is built, Planning can
 * flag each position it sends (FR-320, ADR-050).
 */
@Transactional(readOnly = true)
public class ServiceAreaCheckService implements ServiceAreaCheck {

    private final ServiceAreas serviceAreas;

    /**
     * Creates the service.
     *
     * @param serviceAreas the company's service area
     */
    public ServiceAreaCheckService(ServiceAreas serviceAreas) {
        this.serviceAreas = serviceAreas;
    }

    @Override
    public boolean contains(GeoPoint point) {
        return serviceAreas.getCurrent().contains(point);
    }
}
