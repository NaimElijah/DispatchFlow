package com.dispatchflow.orders;

import com.dispatchflow.orders.application.service.ServiceAreaCheckService;
import com.dispatchflow.orders.application.service.customer.CustomerQueries;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomersChange;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocation;
import com.dispatchflow.orders.application.service.customer.PlaceCustomerLocationChange;
import com.dispatchflow.orders.application.service.customer.RegisterCustomer;
import com.dispatchflow.orders.application.service.customer.RegisterCustomerChange;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImport;
import com.dispatchflow.orders.application.service.importbatch.ConfirmOrderImportChange;
import com.dispatchflow.orders.application.service.importbatch.DiscardOrderImport;
import com.dispatchflow.orders.application.service.importbatch.DiscardOrderImportChange;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviews;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviewsChange;
import com.dispatchflow.orders.application.service.importbatch.ImportQueries;
import com.dispatchflow.orders.application.service.importbatch.PreviewOrderImport;
import com.dispatchflow.orders.application.service.order.OrderQueries;
import com.dispatchflow.orders.application.service.order.OrdersForDateService;
import com.dispatchflow.orders.application.service.order.PlaceOrder;
import com.dispatchflow.orders.application.service.order.PlaceOrderChange;
import com.dispatchflow.orders.application.service.order.StopOrdersService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Orders' use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a throwing body is never wired (ADR-119 decision 4), except as below. {@code @Import} lets
 * Spring call each constructor, so none is written twice: no {@code @Bean} method and no scan. It
 * stays package-private and lists only this module's {@code application.service} classes
 * ({@code ApplicationRules} rule 15).
 *
 * <p>Some wired classes still have a body that throws, and nothing calls any of those bodies yet.
 * {@code CustomerQueries}, {@code OrderQueries}, {@code ImportQueries} and {@code
 * OrdersForDateService} are wired because their other bodies are built and called (ADR-203). What
 * still throws is {@code get} of the first two, {@code getTemplateColumns} of {@code ImportQueries}
 * and {@code changesSince} of {@code OrdersForDateService}, which is for re-optimization, once that
 * is built. Planning's daily solve takes {@code OrdersForDateService} (ADR-187 decision 9).
 *
 * <p>{@code StopOrdersService} is wired before its own body is built, because Planning's {@code
 * RouteQueriesChange} takes it in its constructor, for a route's printout (ADR-214, which allows
 * this). Its {@code listForOrders} still throws: #232 builds it.
 */
@Configuration(proxyBeanMethods = false)
@Import({
    ConfirmOrderImport.class,
    ConfirmOrderImportChange.class,
    CustomerQueries.class,
    DiscardOrderImport.class,
    DiscardOrderImportChange.class,
    ExpireImportPreviews.class,
    ExpireImportPreviewsChange.class,
    GeocodeCustomers.class,
    GeocodeCustomersChange.class,
    ImportQueries.class,
    OrderQueries.class,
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
