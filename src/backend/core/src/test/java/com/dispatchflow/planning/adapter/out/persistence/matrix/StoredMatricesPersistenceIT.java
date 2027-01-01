package com.dispatchflow.planning.adapter.out.persistence.matrix;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import com.dispatchflow.CapturedLogs;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.Transactions;
import com.dispatchflow.planning.application.port.out.StoredMatrices;
import com.dispatchflow.planning.application.port.out.TravelMatrix;
import com.dispatchflow.planning.application.port.out.plan.PlanRepository;
import com.dispatchflow.planning.domain.plan.Plan;
import com.dispatchflow.planning.domain.plan.PlansOnDate;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.GeoPoint;
import com.dispatchflow.shared.JobId;
import com.dispatchflow.shared.PlanId;
import com.dispatchflow.shared.StoredStateInvalid;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link StoredMatrices} against a real PostgreSQL (ADR-052, ADR-231): a plan's matrix is stored
 * beside the plan, found again by its list of locations, and replaced by a matrix over another list.
 *
 * <p>The database is shared and never cleaned, so test {@code n} keys its own plan, on a date no other
 * test uses.
 */
@IntegrationTest
class StoredMatricesPersistenceIT {

    /** "matr", so these tests' plans and jobs are told apart from every other test's. */
    private static final long KEY_PREFIX = 0x0190a5e2_6d61_7472L;

    /** Far enough ahead that no other test's plan is on the dates from here. */
    private static final LocalDate FIRST_DATE = LocalDate.of(9_850, 1, 1);

    private static final Instant OPENED = Instant.parse("2026-12-28T08:00:00Z");

    private static final GeoPoint DEPOT = GeoPoint.of(31.2455, 34.7925);
    private static final GeoPoint NORTH = GeoPoint.of(31.262, 34.7915);
    private static final GeoPoint EAST = GeoPoint.of(31.25, 34.8);

    /** Three locations' matrix, row-major, as OSRM's table gives it, a fraction rounded up. */
    private static final TravelMatrix THREE = new TravelMatrix(
            List.of(DEPOT, NORTH, EAST),
            List.of(0, 207, 267, 220, 0, 392, 256, 380, 0),
            List.of(0, 1_545, 2_444, 1_787, 0, 3_851, 2_578, 3_889, 0));

    @RegisterExtension
    final CapturedLogs logs = CapturedLogs.of(JpaStoredMatrices.class);

    @Autowired
    private StoredMatrices matrices;

    @Autowired
    private PlanRepository plans;

    @Autowired
    private Transactions transactions;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void GivenAStoredMatrix_WhenOf_ThenTheSameLocationsSecondsAndMetres() {
        PlanId plan = storeDraftPlan(1);

        transactions.inTransaction(() -> matrices.store(plan, jobId(1), THREE));

        assertThat(matrices.of(plan)).contains(THREE);
    }

    @Test
    void GivenAPlanNeverSolved_WhenOf_ThenEmpty() {
        PlanId plan = storeDraftPlan(2);

        assertThat(matrices.of(plan)).isEmpty();
        assertThat(matrices.findMatching(plan, THREE.locations())).isEmpty();
    }

    @Test
    void GivenTheSameLocationsInTheSameOrder_WhenAMatchIsLookedUp_ThenTheStoredMatrix() {
        PlanId plan = storeDraftPlan(3);
        transactions.inTransaction(() -> matrices.store(plan, jobId(3), THREE));

        assertThat(matrices.findMatching(plan, List.of(DEPOT, NORTH, EAST))).contains(THREE);
    }

    @Test
    void GivenTheSameLocationsInAnotherOrder_WhenAMatchIsLookedUp_ThenEmpty() {
        PlanId plan = storeDraftPlan(4);
        transactions.inTransaction(() -> matrices.store(plan, jobId(4), THREE));

        assertThat(matrices.findMatching(plan, List.of(NORTH, DEPOT, EAST))).isEmpty();
        assertThat(matrices.findMatching(plan, List.of(DEPOT, NORTH))).isEmpty();
    }

    @Test
    void GivenASecondStoreOverAnotherList_WhenOf_ThenTheNewMatrix() {
        PlanId plan = storeDraftPlan(5);
        TravelMatrix two = new TravelMatrix(List.of(DEPOT, EAST), List.of(0, 267, 256, 0), List.of(0, 2_444, 2_578, 0));
        transactions.inTransaction(() -> matrices.store(plan, jobId(5), THREE));

        transactions.inTransaction(() -> matrices.store(plan, jobId(50), two));

        assertThat(matrices.of(plan)).contains(two);
        assertThat(matrices.findMatching(plan, THREE.locations())).isEmpty();
        assertThat(jobOfRow(plan)).isEqualTo(jobId(50).value());
    }

    @Test
    void GivenASecondStoreOverTheSameList_WhenStored_ThenTheRowIsUnchanged() {
        PlanId plan = storeDraftPlan(6);
        transactions.inTransaction(() -> matrices.store(plan, jobId(6), THREE));
        Map<String, Object> first = readStoredRow(plan);
        TravelMatrix slower =
                new TravelMatrix(THREE.locations(), List.of(0, 300, 300, 300, 0, 300, 300, 300, 0), THREE.metres());

        transactions.inTransaction(() -> matrices.store(plan, jobId(60), slower));

        assertThat(readStoredRow(plan)).isEqualTo(first);
        assertThat(matrices.of(plan)).contains(THREE);
    }

    @Test
    void GivenNoRouteEntries_WhenRoundTripped_ThenMinusOneKept() {
        PlanId plan = storeDraftPlan(7);
        int none = TravelMatrix.NO_ROUTE;
        TravelMatrix cut = new TravelMatrix(
                THREE.locations(),
                List.of(0, none, 267, none, 0, none, 256, none, 0),
                List.of(0, none, 2_444, none, 0, none, 2_578, none, 0));

        transactions.inTransaction(() -> matrices.store(plan, jobId(7), cut));

        assertThat(matrices.of(plan)).contains(cut);
        assertThat(matrices.findMatching(plan, cut.locations())).contains(cut);
    }

    @Test
    void GivenADroppedList_WhenRead_ThenOfIsEmptyAndMatchingStillGivesTheMatrix() {
        PlanId plan = storeDraftPlan(8);
        transactions.inTransaction(() -> matrices.store(plan, jobId(8), THREE));

        // As retention will leave it (ADR-121 decision 8).
        changeStoredRow(plan, "locations = NULL");

        assertThat(matrices.of(plan)).isEmpty();
        assertThat(matrices.findMatching(plan, THREE.locations())).contains(THREE);
    }

    @ParameterizedTest
    @CsvSource(
            quoteCharacter = '"',
            value = {"9, seconds = 'not deflate'", "10, metres = substring(metres FOR 5)"})
    void GivenDamagedNumbers_WhenAMatchIsLookedUp_ThenNoMatchAndAnErrorNamesThePlan(int n, String damage) {
        PlanId plan = storeDraftPlan(n);
        transactions.inTransaction(() -> matrices.store(plan, jobId(n), THREE));
        changeStoredRow(plan, damage);

        assertThat(matrices.findMatching(plan, THREE.locations())).isEmpty();

        assertThat(logs.at(Level.ERROR))
                .singleElement()
                .satisfies(line -> assertThat(CapturedLogs.keyValues(line)).containsEntry("plan", plan.value()));
        assertThatThrownBy(() -> matrices.of(plan)).isInstanceOf(StoredStateInvalid.class);
    }

    @ParameterizedTest
    @CsvSource(
            quoteCharacter = '"',
            value = {
                "11, locations_hash = 'short', plan_matrix_hash_is_sha256",
                "12, locations = '{}', plan_matrix_locations_are_a_list",
                "13, metres = '', plan_matrix_parts_are_not_empty"
            })
    void GivenARowNoMatrixHas_WhenWritten_ThenTheTableRefusesIt(int n, String assignment, String constraint) {
        PlanId plan = storeDraftPlan(n);
        transactions.inTransaction(() -> matrices.store(plan, jobId(n), THREE));

        assertThatThrownBy(() -> changeStoredRow(plan, assignment))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    @Test
    void GivenAPlanThatDoesNotExist_WhenStored_ThenRefused() {
        PlanId unknown = PlanId.of(new UUID(KEY_PREFIX, 999));

        assertThatThrownBy(() -> transactions.inTransaction(() -> matrices.store(unknown, jobId(999), THREE)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Damages or empties a plan's row by hand, as nothing in the application does. */
    private void changeStoredRow(PlanId plan, String assignment) {
        jdbc.sql("UPDATE planning.plan_matrix SET " + assignment + " WHERE plan_id = :plan")
                .param("plan", plan.value())
                .update();
    }

    /**
     * A plan stored as a draft, on a date of its own, since a matrix's row needs its plan's (the
     * table's foreign key).
     */
    private PlanId storeDraftPlan(int n) {
        PlanId plan = PlanId.of(new UUID(KEY_PREFIX, n));
        DeliveryDate date = DeliveryDate.of(FIRST_DATE.plusDays(n));
        transactions.inTransaction(() -> plans.add(Plan.open(plan, date, PlansOnDate.none(), date.value(), OPENED)));
        return plan;
    }

    private static JobId jobId(int n) {
        return JobId.of(new UUID(KEY_PREFIX, 1_000 + n));
    }

    private Map<String, Object> readStoredRow(PlanId plan) {
        return jdbc.sql("""
                        SELECT job_id, encode(locations_hash, 'hex') AS hash, locations::text AS locations,
                               encode(seconds, 'hex') AS seconds, encode(metres, 'hex') AS metres
                        FROM planning.plan_matrix WHERE plan_id = :plan""").param("plan", plan.value()).query().singleRow();
    }

    private UUID jobOfRow(PlanId plan) {
        return jdbc.sql("SELECT job_id FROM planning.plan_matrix WHERE plan_id = :plan")
                .param("plan", plan.value())
                .query(UUID.class)
                .single();
    }
}
