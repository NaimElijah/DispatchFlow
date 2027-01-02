package com.dispatchflow.fleet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.fleet.application.port.out.DriverRepository;
import com.dispatchflow.fleet.application.port.out.DriverView;
import com.dispatchflow.fleet.application.port.out.FleetViews;
import com.dispatchflow.fleet.domain.ActiveState;
import com.dispatchflow.fleet.domain.PlanUses;
import com.dispatchflow.fleet.domain.ShiftHours;
import com.dispatchflow.fleet.domain.driver.Driver;
import com.dispatchflow.fleet.domain.driver.DriverContact;
import com.dispatchflow.fleet.domain.driver.DriverName;
import com.dispatchflow.fleet.domain.driver.DriverStatus;
import com.dispatchflow.fleet.domain.driver.WeeklyShifts;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.IsraelDateTime;
import com.dispatchflow.shared.PhoneNumber;
import com.dispatchflow.shared.StoredStateInvalid;
import com.dispatchflow.shared.VehicleId;
import com.dispatchflow.shared.Version;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link JpaFleetViews#listDrivers} against PostgreSQL (ADR-178): every driver record, in each
 * state, comes back whole with its version, in the order they were registered whatever their IDs
 * sort as, and a damaged row is a {@code StoredStateInvalid} incident.
 *
 * <p>The read answers every driver, and other classes store some, so each test starts by deleting
 * them. It ends the same way, because a damaged row left behind would fail any other class that
 * loads every driver.
 */
@IntegrationTest
class DriverViewsPersistenceIT {

    private static final long KEY_PREFIX = 0x0190a5e2_7669_6577L;
    private static final Instant RETIRED_AT = Instant.parse("2030-06-11T07:00:00Z");
    private static final Instant RETENTION_END =
            RETIRED_AT.atZone(IsraelDateTime.ZONE).plus(Driver.RETENTION).toInstant();
    private static final LocalDate RETIRED_ON = LocalDate.of(2030, 6, 11);
    private static final ShiftHours DAY = ShiftHours.of(LocalTime.of(8, 0), LocalTime.of(16, 0));
    private static final ShiftHours MORNING = ShiftHours.of(LocalTime.of(6, 0), LocalTime.of(14, 0));
    private static final ShiftHours EVENING = ShiftHours.of(LocalTime.of(14, 30), LocalTime.of(22, 0));
    private static final WeeklyShifts TWO_DAYS =
            WeeklyShifts.of(Map.of(DayOfWeek.SUNDAY, MORNING, DayOfWeek.FRIDAY, EVENING));
    private static final WeeklyShifts ONE_DAY = WeeklyShifts.of(Map.of(DayOfWeek.MONDAY, EVENING));

    @Autowired
    private FleetViews views;

    @Autowired
    private DriverRepository drivers;

    @Autowired
    private Transactions transactions;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @BeforeEach
    @AfterEach
    void deleteEveryDriver() {
        owner.sql("DELETE FROM fleet.driver_weekly_shift").update();
        owner.sql("DELETE FROM fleet.driver").update();
    }

    @Test
    void GivenDriversInEveryState_WhenTheDriversViewIsRead_ThenEachComesWithItsVersionInScreenOrder() {
        // Registered from the highest ID to the lowest, so a read in ID order would fail.
        registerDriver(5);
        registerDriver(4);
        changeStoredDriver(4, driver -> driver.changeWeeklyShifts(TWO_DAYS));
        changeStoredDriver(4, driver -> driver.changeDetails(contact(40), MORNING, vehicleId(40)));
        registerDriver(3);
        changeStoredDriver(3, driver -> driver.changeWeeklyShifts(ONE_DAY));
        changeStoredDriver(3, driver -> driver.retire(PlanUses.none(), RETIRED_ON, RETIRED_AT));
        registerDriver(2);
        changeStoredDriver(2, driver -> driver.retire(PlanUses.none(), RETIRED_ON, RETIRED_AT));
        changeStoredDriver(2, driver -> driver.anonymize(RETENTION_END));
        registerDriver(1);
        changeStoredDriver(1, driver -> driver.anonymizeWithAccount(RETIRED_AT));

        assertThat(views.listDrivers())
                .containsExactly(
                        driverView(5, new DriverStatus.Active(), Optional.of(contact(5)), WeeklyShifts.none(), 0),
                        new DriverView(
                                accountId(4),
                                new DriverStatus.Active(),
                                Optional.of(contact(40)),
                                MORNING,
                                vehicleId(40),
                                TWO_DAYS,
                                Version.of(2)),
                        driverView(3, new DriverStatus.Retired(RETIRED_AT), Optional.of(contact(3)), ONE_DAY, 2),
                        driverView(
                                2,
                                new DriverStatus.Anonymized(Optional.of(RETIRED_AT), RETENTION_END),
                                Optional.empty(),
                                WeeklyShifts.none(),
                                2),
                        driverView(
                                1,
                                new DriverStatus.Anonymized(Optional.empty(), RETIRED_AT),
                                Optional.empty(),
                                WeeklyShifts.none(),
                                1));
    }

    @Test
    void GivenNoDrivers_WhenTheDriversViewIsRead_ThenItIsEmpty() {
        assertThat(views.listDrivers()).isEmpty();
    }

    /** Each damage passes the schema's own checks, so only the read can refuse it. */
    static Stream<Arguments> damages() {
        return Stream.of(
                Arguments.of(
                        "UPDATE fleet.driver SET name = NULL, phone = NULL",
                        "a driver has a name and phone exactly until they are anonymized"),
                Arguments.of(
                        "UPDATE fleet.driver SET default_shift_starts_at = TIME '20:00', "
                                + "default_shift_ends_at = TIME '06:00'",
                        "a stored value is refused with INVALID_SHIFT"),
                Arguments.of(
                        "UPDATE fleet.driver SET name = '   '", "a stored value is refused with BLANK_DRIVER_NAME"),
                Arguments.of(
                        "UPDATE fleet.driver SET status = 'ANONYMIZED', name = NULL, phone = NULL, "
                                + "retired_at = '2030-06-11T07:00:00Z', anonymized_at = '2029-06-11T07:00:00Z'",
                        "a retired driver's anonymization is not dated before their retirement"),
                Arguments.of(
                        "UPDATE fleet.driver_weekly_shift SET ends_at = starts_at",
                        "a stored value is refused with INVALID_SHIFT"));
    }

    @ParameterizedTest
    @MethodSource("damages")
    void GivenADamagedRowTheSchemaLetsThrough_WhenTheDriversViewIsRead_ThenStoredStateInvalidNamesTheRule(
            String damage, String rule) {
        registerDriver(6);
        changeStoredDriver(6, driver -> driver.changeWeeklyShifts(ONE_DAY));
        assertThat(owner.sql(damage).update()).isOne();

        Throwable thrown = catchThrowable(() -> views.listDrivers());

        // Hibernate wraps what a converter throws, so a refused name is a cause and the rest are not.
        assertThat(Stream.iterate(thrown, Objects::nonNull, Throwable::getCause)
                        .filter(StoredStateInvalid.class::isInstance)
                        .map(StoredStateInvalid.class::cast)
                        .map(StoredStateInvalid::detail))
                .contains(rule);
    }

    private void registerDriver(int n) {
        transactions.inTransaction(() -> drivers.add(
                Driver.register(accountId(n), contact(n), DAY, vehicleId(n), ActiveState.ACTIVE, Optional.empty())));
    }

    private void changeStoredDriver(int n, Consumer<Driver> change) {
        transactions.inTransaction(() -> {
            Driver driver = drivers.find(accountId(n)).orElseThrow();
            change.accept(driver);
            drivers.save(driver);
        });
    }

    private static DriverView driverView(
            int n, DriverStatus status, Optional<DriverContact> contact, WeeklyShifts weeklyShifts, long version) {
        return new DriverView(accountId(n), status, contact, DAY, vehicleId(n), weeklyShifts, Version.of(version));
    }

    private static AccountId accountId(int n) {
        return AccountId.of(new UUID(KEY_PREFIX, n));
    }

    private static VehicleId vehicleId(int n) {
        return VehicleId.of(new UUID(KEY_PREFIX + 1, n));
    }

    /** A name and an Israeli mobile number of its own for each {@code n}. */
    private static DriverContact contact(int n) {
        return new DriverContact(
                DriverName.of("Driver " + n), PhoneNumber.ofStored("+97252%07d".formatted(4_000_000 + n)));
    }
}
