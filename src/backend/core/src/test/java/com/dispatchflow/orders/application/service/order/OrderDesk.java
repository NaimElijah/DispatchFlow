package com.dispatchflow.orders.application.service.order;

import com.dispatchflow.DaysAhead;
import com.dispatchflow.TestActors;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.customer.RegisteredCustomer;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.OrderId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

/**
 * Places a date's orders the way a dispatcher does, through the use cases the API calls, for an
 * integration test that needs orders stored on a date, such as one that runs a solve (#211). Each
 * customer is registered with a default window and service time, then located by hand at a point
 * inside the service area, so its orders are never dropped as missing location (BR-14) nor flagged
 * outside the area (FR-217). Every call commits, so a test keeps its orders on a date no other test
 * uses.
 *
 * @param registerCustomer the use case that registers a customer
 * @param placeCustomerLocation the use case that places a customer's location by hand
 * @param placeOrder the use case that places an order
 */
public record OrderDesk(
        RegisterCustomer registerCustomer, PlaceCustomerLocation placeCustomerLocation, PlaceOrder placeOrder) {

    /** Every customer's default window, which its orders take (BR-49). */
    private static final RegisterCustomer.ProposedDefaults DEFAULTS =
            new RegisterCustomer.ProposedDefaults(LocalTime.of(8, 0), LocalTime.of(18, 0), Optional.of(5));

    /**
     * Registers a customer and places its location by hand.
     *
     * @param name its name, which a test may look for in a list
     * @param at where it is, inside the service area
     * @return the customer
     */
    public CustomerId registerCustomerAt(String name, GeoPoint at) {
        RegisteredCustomer registered = registerCustomer.register(
                TestActors.dispatcher(),
                new RegisterCustomer.Command(
                        name, "03-123-4567", "הרצל 1, באר שבע", Optional.empty(), Optional.of(DEFAULTS)));
        placeCustomerLocation.place(TestActors.dispatcher(), registered.customer(), at, registered.version());
        return registered.customer();
    }

    /**
     * Places an order of 10 kg and 50 litres for a customer on a date, taking its default window
     * and service time.
     *
     * @param customer the customer
     * @param date the date, from today to a year ahead (BR-116, BR-141); see {@link DaysAhead}
     * @return the order
     */
    public OrderId placeOrder(CustomerId customer, LocalDate date) {
        return placeOrder
                .place(
                        TestActors.dispatcher(),
                        new PlaceOrder.Command(
                                customer,
                                date,
                                Optional.empty(),
                                BigDecimal.TEN,
                                BigDecimal.valueOf(50),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty()))
                .order();
    }
}
