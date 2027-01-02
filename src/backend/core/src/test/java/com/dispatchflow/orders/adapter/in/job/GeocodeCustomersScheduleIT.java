package com.dispatchflow.orders.adapter.in.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.config.TaskManagementConfigUtils;

/**
 * The geocoding schedule under the {@code test} profile: the job is wired, and nothing schedules it,
 * so no run starts during a test unasked. A test that needs a run calls {@code
 * GeocodeCustomers.geocodeDue} itself.
 */
@IntegrationTest
class GeocodeCustomersScheduleIT {

    @Autowired
    private ApplicationContext context;

    @Test
    void GivenTheTestProfile_WhenTheContextStarts_ThenNoGeocodingScheduleRuns() {
        assertThat(context.getBeansOfType(GeocodeCustomersSchedule.class)).hasSize(1);
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME))
                .isFalse();
        assertThat(context.getBeansOfType(ScheduledTaskHolder.class)).isEmpty();
    }
}
