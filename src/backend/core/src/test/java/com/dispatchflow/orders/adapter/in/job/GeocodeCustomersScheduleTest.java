package com.dispatchflow.orders.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomersChange;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * One run of the geocoding schedule, against the job on in-memory fakes: what it logs, and that a
 * run that fails is logged with no address and no point, and stops nothing (NFR-19).
 */
class GeocodeCustomersScheduleTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(GeocodeCustomersSchedule.class);

    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final InMemoryGeocodeRequests requests = new InMemoryGeocodeRequests();

    private GeocodeCustomersSchedule schedule(Function<NormalizedAddress, Optional<GeocodeMatch>> lookUp) {
        Geocoder geocoder = new Geocoder() {
            @Override
            public Optional<GeocodeMatch> lookUp(NormalizedAddress address) {
                return lookUp.apply(address);
            }

            @Override
            public int forgetUnusedSince(Instant cutoff) {
                throw new UnsupportedOperationException("the job never forgets");
            }
        };
        GeocodeCustomersChange change = new GeocodeCustomersChange(
                requests, customers, () -> CustomerBuilder.AREA, new AuditLogService(new AppendedAuditRecords()));
        return new GeocodeCustomersSchedule(
                new GeocodeCustomers(geocoder, point -> 0, new FixedClock(NOW, TODAY), change));
    }

    private void aCustomerWaiting() {
        Customer customer = CustomerBuilder.aCustomer().build();
        customers.holding(customer);
        requests.request(customer.id(), customer.normalizedAddress().orElseThrow(), NOW.minusSeconds(30));
    }

    @Test
    void GivenNothingDue_WhenTheScheduleRuns_ThenItLogsNothing() {
        schedule(address -> Optional.empty()).geocodeDue();

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenARequestDue_WhenTheScheduleRuns_ThenItLogsHowManyItFinished() {
        aCustomerWaiting();

        schedule(address -> Optional.empty()).geocodeDue();

        assertThat(logs.at(Level.INFO))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("finished", 1));
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenTheDaysCapAlreadyReached_WhenTheScheduleRunsTwice_ThenItWarnsOnce() {
        aCustomerWaiting();
        requests.withTriedOn(TODAY, 1_000);
        GeocodeCustomersSchedule schedule = schedule(address -> Optional.empty());

        schedule.geocodeDue();
        schedule.geocodeDue();

        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("day", "2026-12-21"));
        assertThat(requests.waiting()).hasSize(1);
    }

    @Test
    void GivenARunThatUsesTheDaysLastLookup_WhenTheScheduleRuns_ThenItWarns() {
        aCustomerWaiting();
        requests.withTriedOn(TODAY, 999);

        schedule(address -> Optional.empty()).geocodeDue();

        assertThat(logs.at(Level.WARN)).hasSize(1);
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenARunThatFails_WhenTheScheduleRuns_ThenItLogsAnErrorWithNoAddressAndStopsNothing() {
        aCustomerWaiting();
        GeocodeCustomersSchedule failing = schedule(address -> {
            throw new IllegalStateException("broken on " + address.text());
        });

        failing.geocodeDue();

        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsEntry("exception", "IllegalStateException");
            assertThat(String.join(" ", CapturedLogs.textsOf(line))).doesNotContain("הרצל");
        });
        assertThat(requests.waiting()).hasSize(1);
    }
}
