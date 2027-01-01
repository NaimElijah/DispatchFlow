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
 * so a throwing body is never wired (ADR-119 decision 4), but as below. {@code @Import} lets Spring
 * call each constructor, so none is written twice: no {@code @Bean} method and no scan. It stays
 * package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@code OrdersForDateService} was wired before its body was built, because Planning's daily
 * solve takes it (ADR-187 decision 9), and #211 built its {@code listUncancelledOn}; its {@code
 * changesSince} still throws, which only re-optimization calls. {@code ServiceAreaCheckService} was
 * wired early for the same reason, and #209 built it. {@code StopOrdersService} is wired the same
 * way, because Planning's {@code RouteQueries} takes it for a route's printout, which nothing calls
 * yet: #232 builds it. ADR-214 makes this the rule: a class a built use case's constructor needs is
 * wired before its own bodies are built.
 *
 * <p>{@code CustomerQueries} is wired once its first called body is built (ADR-203): its {@code
 * search}, which #196 builds, its {@code listFlaggedAddresses}, which #219 builds, its {@code
 * getGeocodingBacklog}, which #396 builds, and its {@code listLikelyDuplicates}, which #535 builds,
 * while its {@code get} still throws until its ticket builds it. {@code OrderQueries} is wired the
 * same way: its {@code listForDate}, which #211 built, and its {@code search}, which #533 builds,
 * while its {@code get} still throws until its ticket builds it; and {@code ImportQueries}: its
 * {@code getPreview} and {@code getPreviewOrRejectedRows}, which #213 built, while its {@code
 * getTemplateColumns} still throws.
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
