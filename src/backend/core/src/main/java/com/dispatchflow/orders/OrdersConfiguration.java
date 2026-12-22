package com.dispatchflow.orders;

import com.dispatchflow.orders.application.service.ServiceAreaCheckService;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomersChange;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocationChange;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.customer.RegisterCustomerChange;
import com.dispatchflow.orders.application.service.importbatch.PreviewOrderImport;
import com.dispatchflow.orders.application.service.order.OrdersForDateService;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.orders.application.service.order.PlaceOrderChange;
import com.dispatchflow.orders.application.service.order.StopOrdersService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Orders' use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a throwing body is never wired (ADR-119 decision 4), but as below. {@code @Import} lets Spring
 * call each constructor, so none is written twice: no {@code @Bean} method and no scan. It stays
 * package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@code OrdersForDateService} is wired before its body is built, because Planning's daily solve
 * takes it (ADR-187 decision 9): its body still throws, and #211 builds it without touching this
 * list. {@code ServiceAreaCheckService} was wired early for the same reason, and #209 built it.
 * {@code StopOrdersService} is wired the same way, because Planning's {@code RouteQueries} takes it
 * for a route's printout, which nothing calls yet: #232 builds it.
 *
 * <p>{@code CustomerQueries} is wired once its first called body is built (ADR-203): its {@code
 * search}, which #196 builds, and its {@code flagged}, which #219 builds, while its other reads
 * ({@code show}, {@code likelyDuplicates} and {@code geocodingBacklog}) still throw until their
 * tickets build them.
 */
@Configuration(proxyBeanMethods = false)
@Import({
    CustomerQueries.class,
    GeocodeCustomers.class,
    GeocodeCustomersChange.class,
    OrdersForDateService.class,
    PlaceCustomerLocation.class,
    PlaceCustomerLocationChange.class,
    PlaceOrder.class,
    PlaceOrderChange.class,
    PreviewOrderImport.class,
    RegisterCustomer.class,
    RegisterCustomerChange.class,
    ServiceAreaCheckService.class,
    StopOrdersService.class
})
class OrdersConfiguration {}
