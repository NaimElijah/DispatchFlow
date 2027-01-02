package com.dispatchflow.orders.application.service.customer;

import static com.dispatchflow.orders.domain.CustomerBuilder.ALSO_INSIDE;
import static com.dispatchflow.orders.domain.CustomerBuilder.AREA;
import static com.dispatchflow.orders.domain.CustomerBuilder.INSIDE;
import static com.dispatchflow.orders.domain.CustomerBuilder.OUTSIDE;
import static com.dispatchflow.orders.domain.CustomerBuilder.aCustomer;
import static com.dispatchflow.shared.DomainAssertions.assertRefused;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.TestActors;
import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.AuditRecord;
import com.dispatchflow.audit.domain.ErrorCode;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.OrdersError.CustomerAnonymized;
import com.dispatchflow.orders.domain.OrdersError.CustomerRetired;
import com.dispatchflow.orders.domain.OrdersError.OutsideServiceArea;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.Version;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.NotFound;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Placing a customer's location by hand (FR-14, FR-215, FR-217, FR-218, FR-320, BR-13, BR-76),
 * against an in-memory customer store, a fixed service area and the real audit log over an
 * in-memory store: the change places the point, clears the flags and records its success, and the
 * use case records each refusal but a stale version's, once the change has refused (ADR-110,
 * ADR-149, ADR-150).
 */
class PlaceCustomerLocationTest {

    private static final Instant NOW = Instant.parse("2027-06-15T05:00:00.123456Z");
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 15);
    private static final Instant RETIRED = Instant.parse("2026-01-01T08:00:00Z");
    private static final Instant ANONYMIZED = Instant.parse("2027-02-01T08:00:00Z");

    private final Actor dispatcher = TestActors.dispatcher();
    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();

    private PlaceCustomerLocation placeCustomerLocation() {
        FixedClock clock = new FixedClock(NOW, TODAY);
        AuditLogService auditLog = new AuditLogService(appended);
        PlaceCustomerLocationChange change = new PlaceCustomerLocationChange(customers, () -> AREA, clock, auditLog);
        return new PlaceCustomerLocation(change, auditLog, clock);
    }

    private Customer keepInRepository(Customer customer) {
        customers.addSaved(customer);
        return customer;
    }

    private Customer saveFlaggedCustomer() {
        return keepInRepository(aCustomer()
                .geocodedAt(INSIDE, MatchQuality.AMBIGUOUS, AddressFlag.AMBIGUOUS_MATCH, AddressFlag.CREATED_BY_IMPORT)
                .build());
    }

    private Version place(Customer customer, Version expected) {
        return placeCustomerLocation().place(dispatcher, customer.id(), ALSO_INSIDE, expected);
    }

    @Test
    void GivenAFlaggedCustomer_WhenPlacingALocation_ThenItIsHandPlacedAndTheFlagsClear() {
        Customer customer = saveFlaggedCustomer();
        Version loaded = customer.version();

        Version placed = place(customer, loaded);

        assertThat(customer.location()).isEqualTo(new Location.HandPlaced(ALSO_INSIDE));
        assertThat(customer.flags()).isEmpty();
        assertThat(placed).isEqualTo(loaded.next());
        assertThat(customers.storedVersionOf(customer.id())).contains(placed);
    }

    @Test
    void GivenAFlaggedCustomer_WhenPlacingALocation_ThenOneSucceededRecordNamesTheCustomer() {
        Customer customer = saveFlaggedCustomer();

        place(customer, customer.version());

        assertRecorded(AuditOutcome.succeeded(), customer.id());
    }

    @Test
    void GivenAPointOutsideTheArea_WhenPlacing_ThenOutsideServiceArea() {
        Customer customer = saveFlaggedCustomer();

        assertRefused(
                () -> placeCustomerLocation().place(dispatcher, customer.id(), OUTSIDE, customer.version()),
                new OutsideServiceArea());

        assertThat(customer.location()).isEqualTo(new Location.Geocoded(INSIDE, MatchQuality.AMBIGUOUS));
        assertThat(customer.flags()).contains(AddressFlag.AMBIGUOUS_MATCH);
    }

    @Test
    void GivenARetiredCustomer_WhenPlacing_ThenCustomerRetired() {
        Customer retired = keepInRepository(aCustomer().retiredAt(RETIRED).build());
        CustomerRetired refusal = new CustomerRetired(retired.id());

        assertRefused(() -> place(retired, retired.version()), refusal);

        assertRecorded(AuditOutcome.refused(refusal), retired.id());
    }

    @Test
    void GivenAnAnonymizedCustomer_WhenPlacing_ThenCustomerAnonymized() {
        Customer anonymized =
                keepInRepository(aCustomer().anonymizedAt(ANONYMIZED).build());
        CustomerAnonymized refusal = new CustomerAnonymized(anonymized.id());

        assertRefused(() -> place(anonymized, anonymized.version()), refusal);

        assertRecorded(AuditOutcome.refused(refusal), anonymized.id());
    }

    @Test
    void GivenAnOlderVersion_WhenPlacing_ThenStaleVersion() {
        Customer customer = saveFlaggedCustomer();
        Version older = customer.version();
        place(customer, older);
        int recorded = appended.records().size();

        assertThatThrownBy(() -> placeCustomerLocation().place(dispatcher, customer.id(), INSIDE, older))
                .isInstanceOfSatisfying(StaleVersion.class, refusal -> {
                    assertThat(refusal.kind()).isEqualTo("Customer");
                    assertThat(refusal.id()).isEqualTo(customer.id().value());
                    assertThat(refusal.comparedTheRequestsVersion()).isTrue();
                });

        // The first placing stands: the lost update the version guards against (BR-76).
        assertThat(customer.location()).isEqualTo(new Location.HandPlaced(ALSO_INSIDE));
        // A race is the call wrapper's to record, once it answers it (ADR-140 decision 6).
        assertThat(appended.records()).hasSize(recorded);
    }

    @Test
    void GivenANewerVersion_WhenPlacing_ThenStaleVersion() {
        Customer customer = saveFlaggedCustomer();
        Version newer = customer.version().next();

        assertThatThrownBy(() -> place(customer, newer)).isInstanceOf(StaleVersion.class);

        assertThat(customer.flags()).contains(AddressFlag.AMBIGUOUS_MATCH);
    }

    @Test
    void GivenNoSuchCustomer_WhenPlacing_ThenNotFound() {
        CustomerId unknown = CustomerId.of(UUID.fromString("0190a5e2-0000-7000-8000-00000000c0ff"));

        assertThatThrownBy(() -> placeCustomerLocation().place(dispatcher, unknown, ALSO_INSIDE, Version.of(0)))
                .isInstanceOfSatisfying(NotFound.class, refusal -> {
                    assertThat(refusal.kind()).isEqualTo("Customer");
                    assertThat(refusal.id()).isEqualTo(unknown.value());
                });

        assertRecorded(AuditOutcome.refused(ErrorCode.of(NotFound.CODE)), unknown);
    }

    @Test
    void GivenARefusal_WhenPlacing_ThenTheRefusedAttemptIsAudited() {
        Customer customer = saveFlaggedCustomer();
        Version before = customer.version();

        assertRefused(
                () -> placeCustomerLocation().place(dispatcher, customer.id(), OUTSIDE, before),
                new OutsideServiceArea());

        assertRecorded(AuditOutcome.refused(new OutsideServiceArea()), customer.id());
        assertThat(customers.storedVersionOf(customer.id())).contains(before);
    }

    private void assertRecorded(AuditOutcome outcome, CustomerId customer) {
        AuditRecord record = appended.onlyRecord();
        assertThat(record.outcome()).isEqualTo(outcome);
        assertThat(record.records()).isEqualTo(List.of(NamedRecord.of(customer)));
        assertThat(record.at()).isEqualTo(NOW);
        assertThat(record.user()).contains(dispatcher.account());
    }
}
