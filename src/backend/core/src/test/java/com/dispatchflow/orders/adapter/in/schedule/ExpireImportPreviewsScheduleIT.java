package com.dispatchflow.orders.adapter.in.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.DatabaseOwner;
import com.dispatchflow.DaysAhead;
import com.dispatchflow.IntegrationTest;
import com.dispatchflow.orders.domain.ImportBatch;
import com.dispatchflow.shared.application.SettableClock;
import com.jayway.jsonpath.JsonPath;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The import previews' sweep against PostgreSQL (FR-399, NFR-31, ADR-086): a preview uploaded
 * through the API, aged past its hour on the shared {@link SettableClock}, is stored as expired by
 * the job's own method, with no row left and its audit record. Under the {@code test} profile the
 * job is wired and nothing schedules it, so the test calls it, never waiting for the scheduler.
 *
 * <p>The database is shared, so the sweep also expires any other test's preview left past its
 * hour; this class asserts on its own preview alone, dated on its own day, one of {@link DaysAhead}.
 */
@IntegrationTest
class ExpireImportPreviewsScheduleIT {

    private static final int DAY_AHEAD = 190;
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("d/M/yyyy");
    private static final String FILE = "customer_name,address,phone,date,window_start,window_end,"
            + "weight_kg,volume_l,service_min,priority,leave_at_door,reference\n"
            + "Buyer,הנביאים 12 סריקה באר שבע,052-345-6780,"
            + DaysAhead.of(DAY_AHEAD).format(FILE_DATE)
            + ",08:00,12:00,1.5,2,15,3,no,\n";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    @DatabaseOwner
    private JdbcClient owner;

    @Autowired
    private SettableClock clock;

    @Autowired
    private ExpireImportPreviewsSchedule schedule;

    @Autowired
    private ApplicationContext context;

    @Test
    void GivenAnExpiredPreview_WhenTheSweepRuns_ThenItsRowsAreGoneFromTheDatabase() {
        UUID batch = UUID.fromString(uploadFile());
        assertThat(countRowsOf(batch)).isEqualTo(1);
        clock.advanceBy(ImportBatch.PREVIEW_LIFETIME.plus(Duration.ofMinutes(1)));

        schedule.expireDue();

        assertThat(countRowsOf(batch)).isZero();
        assertThat(owner.sql("SELECT state FROM orders.import_batch WHERE id = ?")
                        .param(batch)
                        .query(String.class)
                        .single())
                .isEqualTo("EXPIRED");
        assertThat(auditRecordsNaming(batch))
                .containsExactlyInAnyOrder("previewOrderImport SUCCEEDED", "expireImportPreviews SUCCEEDED");
    }

    @Test
    void GivenAPreviewWithinItsHour_WhenTheSweepRuns_ThenItKeepsItsRows() {
        UUID batch = UUID.fromString(uploadFile());
        clock.advanceBy(Duration.ofMinutes(59));

        schedule.expireDue();

        assertThat(countRowsOf(batch)).isEqualTo(1);
        assertThat(auditRecordsNaming(batch)).containsExactly("previewOrderImport SUCCEEDED");
    }

    @Test
    void GivenAStoredPreviewThatCannotLoad_WhenTheSweepRuns_ThenTheRestLoseTheirRowsAndItKeepsItsOwn() {
        UUID damaged = UUID.fromString(uploadFile());
        clock.advanceBy(Duration.ofSeconds(1));
        UUID left = UUID.fromString(uploadFile());
        // A stored error naming a record that moved (ADR-127 decision 7). The older preview is swept first.
        owner.sql("UPDATE orders.import_row SET errors = ? WHERE import_batch_id = ?")
                .params("[{\"type\":\"com.dispatchflow.orders.domain.MovedError\",\"value\":{}}]", damaged)
                .update();
        try {
            clock.advanceBy(ImportBatch.PREVIEW_LIFETIME.plus(Duration.ofMinutes(1)));

            schedule.expireDue();

            assertThat(countRowsOf(left)).isZero();
            assertThat(countRowsOf(damaged)).isEqualTo(1);
        } finally {
            // No other class's sweep or read may meet the damaged row.
            owner.sql("DELETE FROM orders.import_row WHERE import_batch_id = ?")
                    .param(damaged)
                    .update();
            owner.sql("DELETE FROM orders.import_batch WHERE id = ?")
                    .param(damaged)
                    .update();
        }
    }

    @Test
    void GivenTheTestProfile_WhenTheContextStarts_ThenTheSweepIsWiredAndNothingSchedulesIt() {
        assertThat(context.getBeansOfType(ExpireImportPreviewsSchedule.class)).hasSize(1);
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME))
                .isFalse();
        assertThat(context.getBeansOfType(ScheduledTaskHolder.class)).isEmpty();
    }

    private String uploadFile() {
        MvcTestResult uploaded = mvc.post()
                .uri("/api/v1/order-imports")
                .multipart()
                .file(new MockMultipartFile("file", "orders.csv", "text/csv", FILE.getBytes(StandardCharsets.UTF_8)))
                .header(
                        HttpHeaders.ACCEPT,
                        MediaType.APPLICATION_JSON_VALUE + ", " + MediaType.APPLICATION_PROBLEM_JSON_VALUE)
                .exchange();
        assertThat(uploaded).hasStatus(HttpStatus.CREATED);
        try {
            return JsonPath.read(uploaded.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.importId");
        } catch (UnsupportedEncodingException unreadable) {
            throw new AssertionError("the answer's body is unreadable", unreadable);
        }
    }

    private int countRowsOf(UUID batch) {
        return owner.sql("SELECT count(*) FROM orders.import_row WHERE import_batch_id = ?")
                .param(batch)
                .query(Integer.class)
                .single();
    }

    /** The operation and outcome of each audit record that names the import. */
    private List<String> auditRecordsNaming(UUID batch) {
        return owner.sql("""
                        SELECT r.operation || ' ' || r.outcome
                        FROM audit.audit_record r JOIN audit.audit_record_named_record n ON n.audit_record_id = r.id
                        WHERE n.kind = 'IMPORT_BATCH' AND n.record_id = ?
                        """).param(batch).query(String.class).list();
    }
}
