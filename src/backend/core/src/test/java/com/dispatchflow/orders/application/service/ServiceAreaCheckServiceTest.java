package com.dispatchflow.orders.application.service;

import static com.dispatchflow.orders.domain.CustomerBuilder.AREA;
import static com.dispatchflow.orders.domain.CustomerBuilder.INSIDE;
import static com.dispatchflow.orders.domain.CustomerBuilder.OUTSIDE;
import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.shared.GeoPoint;
import org.junit.jupiter.api.Test;

/**
 * Whether a position lies inside the current service area, which Planning will ask for each
 * position it sends to a re-optimization (FR-320, ADR-050), against a fixed area.
 */
class ServiceAreaCheckServiceTest {

    private final ServiceAreaCheckService check = new ServiceAreaCheckService(() -> AREA);

    @Test
    void GivenAPointInsideTheArea_WhenChecked_ThenItIsContained() {
        assertThat(check.contains(INSIDE)).isTrue();
    }

    @Test
    void GivenAPointOutsideTheArea_WhenChecked_ThenItIsNotContained() {
        assertThat(check.contains(OUTSIDE)).isFalse();
    }

    @Test
    void GivenAPointOnTheAreasBoundary_WhenChecked_ThenItIsContained() {
        assertThat(check.contains(GeoPoint.of(32.00, 34.80))).isTrue();
    }
}
