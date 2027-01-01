package com.dispatchflow.orders.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.OperationName;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomersChange;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.MDC;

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
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private GeocodeCustomersSchedule scheduleWithLookUp(Function<NormalizedAddress, Optional<GeocodeMatch>> lookUp) {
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
                requests, customers, () -> CustomerBuilder.AREA, new AuditLogService(appended));
        return new GeocodeCustomersSchedule(
                new GeocodeCustomers(geocoder, point -> 0, new FixedClock(NOW, TODAY), change));
    }

    private void addWaitingCustomer() {
        Customer customer = CustomerBuilder.aCustomer().build();
        customers.addSaved(customer);
        requests.add(customer.id(), customer.normalizedAddress().orElseThrow(), NOW.minusSeconds(30));
    }

    @Test
    void GivenNothingDue_WhenTheScheduleRuns_ThenItLogsNothing() {
        scheduleWithLookUp(address -> Optional.empty()).geocodeDue();

        assertThat(logs.events()).isEmpty();
    }

    @Test
    void GivenARequestDue_WhenTheScheduleRuns_ThenItLogsHowManyItFinished() {
        addWaitingCustomer();

        scheduleWithLookUp(address -> Optional.empty()).geocodeDue();

        assertThat(logs.at(Level.INFO))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("finished", 1));
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenARunThatFindsAMatch_WhenTheScheduleRuns_ThenItsLineAndAuditRecordShareOneTraceAndTheStep() {
        addWaitingCustomer();

        scheduleWithLookUp(address -> Optional.of(new GeocodeMatch(CustomerBuilder.INSIDE, MatchQuality.EXACT)))
                .geocodeDue();

        AuditRecord record = appended.onlyRecord();
        assertThat(record.operation()).isEqualTo(new OperationName("geocodeCustomers"));
        assertThat(logs.at(Level.INFO))
                .singleElement()
                .satisfies(line -> assertThat(line.getMDCPropertyMap())
                        .containsEntry("traceId", record.traceId().value()));
        assertThat(MDC.get("traceId")).isNull();
    }

    @Test
    void GivenTheDaysCapAlreadyReached_WhenTheScheduleRunsTwice_ThenItWarnsOnce() {
        addWaitingCustomer();
        requests.withTriesOn(TODAY, 1_000);
        GeocodeCustomersSchedule schedule = scheduleWithLookUp(address -> Optional.empty());

        schedule.geocodeDue();
        schedule.geocodeDue();

        assertThat(logs.at(Level.WARN))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("day", "2026-12-21"));
        assertThat(requests.waiting()).hasSize(1);
    }

    @Test
    void GivenARunThatUsesTheDaysLastLookup_WhenTheScheduleRuns_ThenItWarns() {
        addWaitingCustomer();
        requests.withTriesOn(TODAY, 999);

        scheduleWithLookUp(address -> Optional.empty()).geocodeDue();

        assertThat(logs.at(Level.WARN)).hasSize(1);
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenARunThatFails_WhenTheScheduleRuns_ThenItLogsAnErrorWithNoAddressAndStopsNothing() {
        addWaitingCustomer();
        GeocodeCustomersSchedule failing = scheduleWithLookUp(address -> {
            throw new IllegalStateException("broken on " + address.text());
        });

        failing.geocodeDue();

        assertThat(logs.at(Level.ERROR)).singleElement().satisfies(line -> {
            assertThat(CapturedLogs.keyValues(line)).containsEntry("exception", "IllegalStateException");
            assertThat(line.getThrowableProxy()).isNotNull();
            assertThat(String.join(" ", CapturedLogs.textsOf(line))).doesNotContain("הרצל");
        });
        assertThat(requests.waiting()).hasSize(1);
    }
}
