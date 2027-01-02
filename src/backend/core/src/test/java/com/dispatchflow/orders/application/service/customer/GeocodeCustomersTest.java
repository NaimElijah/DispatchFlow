package com.dispatchflow.orders.application.service.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.audit.domain.AuditOutcome;
import com.dispatchflow.audit.domain.NamedRecord;
import com.dispatchflow.orders.application.port.out.CustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.customer.RoadSnap;
import com.dispatchflow.orders.application.port.out.customer.RoadSnapUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeRequest;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.GeocoderUnavailable;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.domain.Address;
import com.dispatchflow.orders.domain.AddressFlag;
import com.dispatchflow.orders.domain.Customer;
import com.dispatchflow.orders.domain.CustomerBuilder;
import com.dispatchflow.orders.domain.CustomerMatch;
import com.dispatchflow.orders.domain.Location;
import com.dispatchflow.orders.domain.MatchQuality;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.CustomerId;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.application.Clock;
import com.dispatchflow.shared.application.FixedClock;
import com.dispatchflow.shared.application.StaleVersion;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The geocoding job against in-memory fakes and a fixed clock (FR-12, FR-63, FR-64, NFR-135): a
 * found point becomes the location, flagged when the match is partial or ambiguous, far from a road
 * or outside the service area; no match flags it; an outage leaves the request for 24 hours and
 * then gives up; a hand-placed location stays; a request for an address the customer no longer has
 * is dropped with no lookup; the day's cap holds, and one run claims at most 20; a stale save
 * leaves the request for its next try; and an unexpected failure is thrown once the other requests
 * are answered.
 */
class GeocodeCustomersTest {

    /** 21 December 2026 at 12:00 in Israel. */
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private static final CallContext CALL =
            CallContext.serverStep("geocodeCustomers", "5eedc0de5eedc0de5eedc0de5eedc0de");
    private static final double NEAR_A_ROAD = 12;
    private static final CustomerId SECOND = CustomerId.of(UUID.fromString("00000000-0000-4000-8000-0000000000b2"));

    private final InMemoryCustomerRepository customers = new InMemoryCustomerRepository();
    private final InMemoryGeocodeRequests requests = new InMemoryGeocodeRequests();
    private final FakeGeocoder geocoder = new FakeGeocoder();
    private final AppendedAuditRecords appended = new AppendedAuditRecords();
    private RoadSnap roadSnap = point -> NEAR_A_ROAD;
    private CustomerRepository saving = customers;
    private Clock clock = new FixedClock(NOW, TODAY);

    private int geocodeDue() {
        return run().finishedCount();
    }

    private GeocodeCustomers.Run run() {
        GeocodeCustomersChange change =
                new GeocodeCustomersChange(requests, saving, () -> CustomerBuilder.AREA, new AuditLogService(appended));
        return new GeocodeCustomers(geocoder, roadSnap, clock, change).geocodeDue(CALL);
    }

    /** Holds a customer whose address is waiting, requested at {@code requestedAt}. */
    private Customer addWaitingCustomer(CustomerBuilder built, Instant requestedAt) {
        Customer customer = built.build();
        customers.addSaved(customer);
        requests.add(customer.id(), address(customer), requestedAt);
        return customer;
    }

    private Customer addWaitingCustomer() {
        return addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minusSeconds(30));
    }

    /**
     * Holds a second customer, at another address, whose request is newer than {@link
     * #addWaitingCustomer()}'s.
     */
    private Customer addSecondWaitingCustomer() {
        return addWaitingCustomer(
                CustomerBuilder.aCustomer().withIdAndAddress(SECOND, "רח' ביאליק 3, תל אביב"), NOW.minusSeconds(20));
    }

    private static NormalizedAddress address(Customer customer) {
        return customer.normalizedAddress().orElseThrow();
    }

    private Customer storedCustomer(Customer customer) {
        return customers.find(customer.id()).orElseThrow();
    }

    @Test
    void GivenAnExactMatchNearARoad_WhenGeocoding_ThenTheLocationIsStoredWithNoFlag() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);

        int answered = geocodeDue();

        assertThat(answered).isEqualTo(1);
        assertThat(storedCustomer(customer).location())
                .isEqualTo(new Location.Geocoded(CustomerBuilder.INSIDE, MatchQuality.EXACT));
        assertThat(storedCustomer(customer).flags()).isEmpty();
        assertThat(requests.waiting()).isEmpty();
        assertThat(appended.onlyRecord().outcome()).isEqualTo(AuditOutcome.succeeded());
        assertThat(appended.onlyRecord().records()).containsExactly(NamedRecord.of(customer.id()));
        assertThat(appended.onlyRecord().at()).isEqualTo(NOW);
    }

    @Test
    void GivenAPartialMatch_WhenGeocoding_ThenThePartialMatchFlagIsSet() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.PARTIAL);

        geocodeDue();

        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.PARTIAL_MATCH);
        assertThat(storedCustomer(customer).location())
                .isEqualTo(new Location.Geocoded(CustomerBuilder.INSIDE, MatchQuality.PARTIAL));
    }

    @Test
    void GivenAnAmbiguousMatch_WhenGeocoding_ThenTheAmbiguousMatchFlagIsSet() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.AMBIGUOUS);

        geocodeDue();

        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.AMBIGUOUS_MATCH);
    }

    @Test
    void GivenAPointOver300MetresFromARoad_WhenGeocoding_ThenTheFarFromRoadFlagIsSet() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        roadSnap = point -> 301;

        geocodeDue();

        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.FAR_FROM_ROAD);
    }

    @Test
    void GivenAPointOutsideTheArea_WhenGeocoding_ThenTheOutsideServiceAreaFlagIsSet() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.OUTSIDE, MatchQuality.EXACT);

        geocodeDue();

        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.OUTSIDE_SERVICE_AREA);
        assertThat(storedCustomer(customer).location())
                .isEqualTo(new Location.Geocoded(CustomerBuilder.OUTSIDE, MatchQuality.EXACT));
    }

    @Test
    void GivenNoMatch_WhenGeocoding_ThenTheNoMatchFlagIsSet() {
        Customer customer = addWaitingCustomer();

        int answered = geocodeDue();

        assertThat(answered).isEqualTo(1);
        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
        assertThat(storedCustomer(customer).location()).isEqualTo(new Location.Missing());
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenNoMatch_WhenGeocoding_ThenTheRoadNetworkIsNotAsked() {
        addWaitingCustomer();
        roadSnap = point -> {
            throw new AssertionError("no point to snap");
        };

        assertThat(geocodeDue()).isEqualTo(1);
    }

    @Test
    void GivenTheGeocoderDownForAnHour_WhenGeocoding_ThenTheRequestWaits() {
        Customer customer = addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minus(Duration.ofHours(1)));
        geocoder.goDown();

        int answered = geocodeDue();

        assertThat(answered).isZero();
        assertThat(requests.waiting()).hasSize(1);
        assertThat(storedCustomer(customer).flags()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenTheGeocoderDownJustUnder24Hours_WhenGeocoding_ThenTheRequestStillWaits() {
        addWaitingCustomer(
                CustomerBuilder.aCustomer(), NOW.minus(Duration.ofHours(24)).plusSeconds(1));
        geocoder.goDown();

        assertThat(geocodeDue()).isZero();
        assertThat(requests.waiting()).hasSize(1);
    }

    @Test
    void GivenTheGeocoderDownFor24Hours_WhenGeocoding_ThenTheCustomerIsFlaggedNoMatch() {
        Customer customer = addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minus(Duration.ofHours(24)));
        geocoder.goDown();

        int answered = geocodeDue();

        assertThat(answered).isEqualTo(1);
        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
        assertThat(storedCustomer(customer).location()).isEqualTo(new Location.Missing());
        assertThat(requests.waiting()).isEmpty();
    }

    @Test
    void GivenTheRoadNetworkDownForAnHour_WhenGeocoding_ThenTheRequestWaits() {
        Customer customer = addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minus(Duration.ofHours(1)));
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        roadSnap = point -> {
            throw new RoadSnapUnavailable("status 503");
        };

        assertThat(geocodeDue()).isZero();
        assertThat(requests.waiting()).hasSize(1);
        assertThat(storedCustomer(customer).location()).isEqualTo(new Location.Missing());
    }

    @Test
    void GivenTheRoadNetworkDownFor24Hours_WhenGeocoding_ThenTheCustomerIsFlaggedNoMatch() {
        Customer customer = addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minus(Duration.ofHours(25)));
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        roadSnap = point -> {
            throw new RoadSnapUnavailable("status 503");
        };

        assertThat(geocodeDue()).isEqualTo(1);
        assertThat(storedCustomer(customer).flags()).containsExactly(AddressFlag.NO_MATCH);
    }

    @Test
    void GivenAHandPlacedLocation_WhenGeocoding_ThenNothingIsLookedUpAndTheRequestIsDeleted() {
        Customer customer = addWaitingCustomer(
                CustomerBuilder.aCustomer().placedByHandAt(CustomerBuilder.INSIDE), NOW.minusSeconds(30));
        geocoder.answers(address(customer), CustomerBuilder.ALSO_INSIDE, MatchQuality.EXACT);

        int answered = geocodeDue();

        assertThat(answered).isEqualTo(1);
        assertThat(geocoder.lookUps).isEmpty();
        assertThat(storedCustomer(customer).location()).isEqualTo(new Location.HandPlaced(CustomerBuilder.INSIDE));
        assertThat(requests.waiting()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void GivenARequestForAnAddressTheCustomerNoLongerHas_WhenGeocoding_ThenNothingIsLookedUpAndTheRequestIsDeleted() {
        Customer customer = CustomerBuilder.aCustomer().build();
        customers.addSaved(customer);
        requests.add(customer.id(), NormalizedAddress.of(Address.of("רח' ביאליק 3, תל אביב")), NOW.minusSeconds(30));

        int answered = geocodeDue();

        assertThat(answered).isEqualTo(1);
        assertThat(geocoder.lookUps).isEmpty();
        assertThat(requests.waiting()).isEmpty();
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void Given1000LookupsToday_WhenGeocoding_ThenNothingIsClaimed() {
        addWaitingCustomer();
        requests.setTriesOn(TODAY, 1_000);

        assertThat(geocodeDue()).isZero();
        assertThat(geocoder.lookUps).isEmpty();
        assertThat(requests.waiting()).hasSize(1);
        assertThat(requests.countTriesUnderLock(TODAY)).isEqualTo(1_000);
    }

    @Test
    void Given999LookupsToday_WhenGeocoding_ThenOneRequestIsClaimed() {
        Customer customer = addWaitingCustomer(CustomerBuilder.aCustomer(), NOW.minusSeconds(60));
        requests.add(customer.id(), address(customer), NOW.minusSeconds(30));
        requests.setTriesOn(TODAY, 999);

        assertThat(geocodeDue()).isEqualTo(1);
        assertThat(geocoder.lookUps).hasSize(1);
        assertThat(requests.waiting()).extracting(GeocodeRequest::requestedAt).containsExactly(NOW.minusSeconds(30));
        assertThat(requests.countTriesUnderLock(TODAY)).isEqualTo(1_000);
    }

    @Test
    void GivenMoreThan20RequestsDue_WhenGeocoding_ThenOneRunClaimsOnly20() {
        Customer customer = addWaitingCustomer();
        for (int request = 1; request <= 20; request++) {
            requests.add(customer.id(), address(customer), NOW.minusSeconds(30).plusMillis(request));
        }

        geocodeDue();

        assertThat(geocoder.lookUps).hasSize(20);
        assertThat(requests.waiting()).hasSize(1);
        assertThat(requests.countTriesUnderLock(TODAY)).isEqualTo(20);
    }

    @Test
    void Given1000LookupsToday_WhenGeocoding_ThenTheRunSaysTheDaysCapIsReached() {
        addWaitingCustomer();
        requests.setTriesOn(TODAY, 1_000);

        assertThat(run().capReachedOn()).contains(TODAY);
    }

    @Test
    void Given998LookupsToday_WhenOneRequestIsClaimed_ThenTheCapIsNotReached() {
        addWaitingCustomer();
        requests.setTriesOn(TODAY, 998);

        assertThat(run().capReachedOn()).isEmpty();
    }

    @Test
    void GivenARunAt0100InIsrael_WhenItsDaysCapIsReached_ThenNothingIsClaimed() {
        // 01:00 on 21 December in Israel is still 20 December in UTC.
        clock = new FixedClock(Instant.parse("2026-12-20T23:00:00Z"), TODAY);
        addWaitingCustomer(CustomerBuilder.aCustomer(), Instant.parse("2026-12-20T22:59:00Z"));
        requests.setTriesOn(TODAY, 1_000);

        assertThat(geocodeDue()).isZero();
        assertThat(geocoder.lookUps).isEmpty();
    }

    @Test
    void GivenAStaleSaveThenAGoodOne_WhenGeocoding_ThenTheSecondIsStillRecorded() {
        Customer changed = addWaitingCustomer();
        Customer next = addSecondWaitingCustomer();
        geocoder.answers(address(changed), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        geocoder.answers(address(next), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        saving = new ChangedElsewhere(customers, Set.of(changed.id()));

        assertThat(geocodeDue()).isEqualTo(1);
        assertThat(storedCustomer(next).location())
                .isEqualTo(new Location.Geocoded(CustomerBuilder.INSIDE, MatchQuality.EXACT));
        assertThat(requests.waiting()).extracting(GeocodeRequest::customer).containsExactly(changed.id());
    }

    @Test
    void GivenAnOutageForOneAddressThenAGoodOne_WhenGeocoding_ThenTheSecondIsStillAnswered() {
        Customer unlucky = addWaitingCustomer();
        Customer next = addSecondWaitingCustomer();
        geocoder.goDownFor(address(unlucky));
        geocoder.answers(address(next), CustomerBuilder.INSIDE, MatchQuality.EXACT);

        assertThat(geocodeDue()).isEqualTo(1);
        assertThat(geocoder.lookUps).containsExactly(address(unlucky), address(next));
        assertThat(requests.waiting()).extracting(GeocodeRequest::customer).containsExactly(unlucky.id());
    }

    @Test
    void GivenLookupsYesterdayInIsrael_WhenGeocodingToday_ThenTheyDontCount() {
        addWaitingCustomer();
        requests.setTriesOn(TODAY.minusDays(1), 1_000);

        assertThat(geocodeDue()).isEqualTo(1);
    }

    @Test
    void GivenAStaleVersionOnSave_WhenRecording_ThenTheRequestStaysForItsNextTry() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        saving = new ChangedElsewhere(customers, Set.of(customer.id()));

        int answered = geocodeDue();

        assertThat(answered).isZero();
        assertThat(requests.waiting()).hasSize(1);
        assertThat(appended.records()).isEmpty();
    }

    @Test
    void
            GivenTheOlderRequestsLookupFailingUnexpectedly_WhenGeocoding_ThenTheNextIsStillAnsweredAndTheFailureIsThrown() {
        Customer failing = addWaitingCustomer();
        Customer next = addSecondWaitingCustomer();
        geocoder.breaksOn(address(failing));
        geocoder.answers(address(next), CustomerBuilder.INSIDE, MatchQuality.EXACT);

        assertThatThrownBy(this::geocodeDue).isInstanceOf(IllegalStateException.class);

        assertThat(storedCustomer(next).location())
                .isEqualTo(new Location.Geocoded(CustomerBuilder.INSIDE, MatchQuality.EXACT));
        assertThat(requests.waiting()).extracting(GeocodeRequest::customer).containsExactly(failing.id());
    }

    @Test
    void GivenTwoRequestsFailingUnexpectedly_WhenGeocoding_ThenTheFirstFailureIsThrownWithTheSecondSuppressed() {
        Customer first = addWaitingCustomer();
        Customer second = addSecondWaitingCustomer();
        geocoder.breaksOn(address(first));
        geocoder.breaksOn(address(second));

        assertThatThrownBy(this::geocodeDue)
                .isInstanceOf(IllegalStateException.class)
                .satisfies(thrown -> assertThat(thrown.getSuppressed()).hasSize(1));
        assertThat(geocoder.lookUps).containsExactly(address(first), address(second));
    }

    @Test
    void GivenTimePassingDuringARun_WhenAnAnswerIsRecorded_ThenItsAuditRecordCarriesTheTimeOfTheChange() {
        Customer customer = addWaitingCustomer();
        geocoder.answers(address(customer), CustomerBuilder.INSIDE, MatchQuality.EXACT);
        clock = new SecondPerRead();

        geocodeDue();

        assertThat(appended.onlyRecord().at()).isAfter(NOW);
    }

    /** A clock one second later at each read, as a run that takes time sees it. */
    private static final class SecondPerRead implements Clock {

        private Instant next = NOW;

        @Override
        public Instant now() {
            Instant now = next;
            next = next.plusSeconds(1);
            return now;
        }

        @Override
        public LocalDate today() {
            return TODAY;
        }
    }

    /** A geocoder that answers what a test told it, no match otherwise, or is down. */
    private static final class FakeGeocoder implements Geocoder {

        private final List<NormalizedAddress> lookUps = new ArrayList<>();
        private final Map<NormalizedAddress, GeocodeMatch> matches = new HashMap<>();
        private final List<NormalizedAddress> broken = new ArrayList<>();
        private final List<NormalizedAddress> unreachable = new ArrayList<>();
        private boolean down;

        void answers(NormalizedAddress address, GeoPoint at, MatchQuality quality) {
            matches.put(address, new GeocodeMatch(at, quality));
        }

        /** Fails on one address with an error the job doesn't expect, as a lock timeout would. */
        void breaksOn(NormalizedAddress address) {
            broken.add(address);
        }

        /** Is down for one address alone, as a provider's outage that ends between two lookups. */
        void goDownFor(NormalizedAddress address) {
            unreachable.add(address);
        }

        void goDown() {
            down = true;
        }

        @Override
        public Optional<GeocodeMatch> lookUp(NormalizedAddress address) {
            lookUps.add(address);
            if (broken.contains(address)) {
                throw new IllegalStateException("broken");
            }
            if (down || unreachable.contains(address)) {
                throw new GeocoderUnavailable("status 503");
            }
            return Optional.ofNullable(matches.get(address));
        }

        @Override
        public int forgetUnusedSince(Instant cutoff) {
            throw new UnsupportedOperationException("the job never forgets");
        }
    }

    /** A customer store where another change saves some customers between a read and a save. */
    private record ChangedElsewhere(InMemoryCustomerRepository customers, Set<CustomerId> changed)
            implements CustomerRepository {

        @Override
        public Optional<Customer> find(CustomerId id) {
            return customers.find(id);
        }

        @Override
        public void add(Customer customer) {
            customers.add(customer);
        }

        @Override
        public void addAll(List<Customer> added) {
            customers.addAll(added);
        }

        @Override
        public void save(Customer customer) {
            if (changed.contains(customer.id())) {
                throw new StaleVersion("Customer", customer.id().value());
            }
            customers.save(customer);
        }

        @Override
        public List<CustomerMatch.Candidate> listMatchCandidatesAt(NormalizedAddress address) {
            return customers.listMatchCandidatesAt(address);
        }

        @Override
        public Map<NormalizedAddress, List<CustomerMatch.Candidate>> listMatchCandidatesAtEach(
                List<NormalizedAddress> addresses) {
            return customers.listMatchCandidatesAtEach(addresses);
        }

        @Override
        public Optional<DeliveryDate> findLastDeliveryDate(CustomerId customer) {
            return customers.findLastDeliveryDate(customer);
        }

        @Override
        public List<CustomerId> listIdsDueForAnonymization(Instant now) {
            return customers.listIdsDueForAnonymization(now);
        }
    }
}
