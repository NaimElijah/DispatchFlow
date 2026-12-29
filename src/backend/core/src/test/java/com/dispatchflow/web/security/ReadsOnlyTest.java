package com.dispatchflow.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.architecture.ProductionClasses;
import com.dispatchflow.shared.adapter.in.web.ReadsOnly;
import org.junit.jupiter.api.Test;

/**
 * The operations whose refusals leave no audit record, though they are sent as a {@code POST}
 * (NFR-23). A mark on an operation that changes something would hide its refused calls, so each one is
 * named here.
 */
class ReadsOnlyTest {

    @Test
    void GivenTheCoresControllers_WhenTheirMarksAreRead_ThenOnlyTheThreeReadsByPostAreMarkedAsReading() {
        assertThat(ProductionClasses.ALL.stream()
                        .flatMap(type -> type.getMethods().stream())
                        .filter(method -> method.isAnnotatedWith(ReadsOnly.class))
                        .map(method -> method.getOwner().getSimpleName() + "." + method.getName()))
                .as("add a method here only if its use case stores nothing, and see ADR-237's triggers")
                .containsExactlyInAnyOrder(
                        "CustomerController.searchCustomers",
                        "CustomerController.findLikelyDuplicateCustomers",
                        "OrderController.searchOrders");
    }
}
