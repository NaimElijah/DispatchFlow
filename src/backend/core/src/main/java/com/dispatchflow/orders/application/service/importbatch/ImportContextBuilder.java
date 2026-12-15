package com.dispatchflow.orders.application.service.importbatch;

import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyNotSetUp;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.OrderRepository;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.DailyWindow;
import com.dispatchflow.orders.domain.DateCapacity;
import com.dispatchflow.orders.domain.ImportContext;
import com.dispatchflow.orders.domain.ImportLine;
import com.dispatchflow.orders.domain.ImportRow;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.orders.domain.OrderDefaults;
import com.dispatchflow.orders.domain.ServiceTime;
import com.dispatchflow.shared.DeliveryDate;
import java.util.Comparator;
import java.util.List;

/**
 * Reads the facts an import's rows are checked against (ADR-086): for each distinct normalized
 * address a parsed row names, the active customers that have it (FR-60, FR-310 to FR-312); for each
 * distinct date, its capacity under the date's lock, read in ascending date order, which is the
 * advisory keys' text order, so two imports that share dates take their locks in one order and
 * can't deadlock (ADR-162 decision 6); and the company's defaults for
 * a customer a row creates (FR-125, ADR-104). {@link PreviewOrderImport} and #213's {@code
 * ConfirmOrderImport} build the context the same way, so it lives here, once.
 */
final class ImportContextBuilder {

    private ImportContextBuilder() {}

    /**
     * Builds the context for an import's rows.
     *
     * @param rows the rows, parsed or unreadable; only parsed rows name an address and a date
     * @param customers where customers are kept, for each address's candidates
     * @param orders where orders are kept, for each date's capacity
     * @param company Access's company profile, for a new customer's defaults
     * @return the context the rows are checked against
     * @throws CompanyNotSetUp when no Admin has set the company profile up yet
     */
    static ImportContext from(
            List<ImportRow> rows, CustomerRepository customers, OrderRepository orders, Company company) {
        List<ImportLine> lines = rows.stream()
                .filter(ImportRow.Parsed.class::isInstance)
                .map(row -> ((ImportRow.Parsed) row).line())
                .toList();
        List<ImportContext.AddressMatch> matches = lines.stream()
                .map(line -> NormalizedAddress.of(line.address()))
                .distinct()
                .map(address ->
                        new ImportContext.AddressMatch(address, CustomerMatch.of(customers.candidatesAt(address))))
                .toList();
        List<DateCapacity> capacities = lines.stream()
                .map(ImportLine::date)
                .distinct()
                .sorted(Comparator.comparing(DeliveryDate::value))
                .map(orders::capacityUnderLock)
                .toList();
        return ImportContext.of(matches, capacities, companyDefaults(company));
    }

    /**
     * The window and service time a customer an import creates starts with, from the company profile.
     *
     * @param company Access's company profile
     * @return the company's defaults
     * @throws CompanyNotSetUp when no Admin has set the company profile up yet
     */
    static OrderDefaults companyDefaults(Company company) {
        CompanyFacts facts = company.profile().orElseThrow(CompanyNotSetUp::new);
        return new OrderDefaults(
                DailyWindow.of(facts.defaultWindowOpens(), facts.defaultWindowCloses()),
                facts.defaultServiceTime().map(duration -> ServiceTime.ofSeconds(duration.toSeconds())));
    }
}
