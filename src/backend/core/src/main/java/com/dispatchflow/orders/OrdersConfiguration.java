package com.dispatchflow.orders;

import com.dispatchflow.orders.application.service.ServiceAreaCheckService;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocationChange;
import com.dispatchflow.orders.application.service.importbatch.PreviewOrderImport;
import com.dispatchflow.orders.application.service.order.OrdersForDateService;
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
 *
 * <p>{@code CustomerQueries} is wired once {@code flagged}, the first of its bodies an adapter
 * calls, is built (#219), because the customer controller serves it (ADR-194). Its other reads
 * still throw, no adapter calls them until the ticket that builds them, and those tickets leave
 * this list as it is.
 */
@Configuration(proxyBeanMethods = false)
@Import({
    CustomerQueries.class,
    OrdersForDateService.class,
    PlaceCustomerLocation.class,
    PlaceCustomerLocationChange.class,
    PreviewOrderImport.class,
    ServiceAreaCheckService.class
})
class OrdersConfiguration {}
