package com.dispatchflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.audit.application.service.AppendedAuditRecords;
import com.dispatchflow.audit.application.service.AuditLogService;
import com.dispatchflow.orders.adapter.in.job.GeocodeCustomersSchedule;
import com.dispatchflow.orders.adapter.in.schedule.ExpireImportPreviewsSchedule;
import com.dispatchflow.orders.application.port.out.InMemoryCustomerRepository;
import com.dispatchflow.orders.application.port.out.InMemoryImportBatchRepository;
import com.dispatchflow.orders.application.port.out.geocoding.GeocodeMatch;
import com.dispatchflow.orders.application.port.out.geocoding.Geocoder;
import com.dispatchflow.orders.application.port.out.geocoding.InMemoryGeocodeRequests;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomers;
import com.dispatchflow.orders.application.service.customer.GeocodeCustomersChange;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviews;
import com.dispatchflow.orders.application.service.importbatch.ExpireImportPreviewsChange;
import com.dispatchflow.orders.domain.NormalizedAddress;
import com.dispatchflow.shared.adapter.in.schedule.EventPublicationRetries;
import com.dispatchflow.shared.application.FixedClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.EventPublication;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.config.Task;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.scheduling.support.CronTrigger;

class SchedulingConfigurationTest {

    private static final String TRACE_ID = "traceId";
    private static final String CALLERS = "4bf92f3577b34da6a3ce929d0e0e4736";
    private static final String WORKERS = "00f067aa0ba902b700f067aa0ba902b7";
    private static final long WAIT_SECONDS = 10;
    private static final String APPLICATION_TASK_EXECUTOR = "applicationTaskExecutor";
    private static final String TASK_SCHEDULER = "taskScheduler";
    // Spring Boot's default thread-name prefix for its application executor.
    private static final String APPLICATION_EXECUTOR_THREADS = "task-";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfiguration.class);

    @AfterEach
    void clearTheMdc() {
        MDC.clear();
    }

    @Test
    void GivenAnAsyncListenerBesideTheScheduler_WhenItRuns_ThenItRunsOnTheApplicationExecutorWithTheCallersMdc() {
        // The scheduler is a task executor too; the listener must still run on the capped one.
        runner.withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
                .withBean(AsyncListener.class)
                .run(context -> {
                    assertThat(context).hasBean(TASK_SCHEDULER);
                    MDC.put(TRACE_ID, CALLERS);

                    context.publishEvent(new Happened());

                    Heard heard = context.getBean(AsyncListener.class).heard().get(WAIT_SECONDS, TimeUnit.SECONDS);
                    assertThat(heard.thread()).isNotEqualTo(Thread.currentThread());
                    assertThat(heard.thread().getName()).startsWith(APPLICATION_EXECUTOR_THREADS);
                    assertThat(heard.mdc()).containsEntry(TRACE_ID, CALLERS);
                });
    }

    @Test
    void GivenAWorkerWithAnMdcOfItsOwn_WhenADecoratedTaskRunsOnIt_ThenTheWorkersMdcIsRestored() {
        MDC.put(TRACE_ID, CALLERS);
        CompletableFuture<@Nullable Map<String, String>> seen = new CompletableFuture<>();
        Runnable decorated = new MdcTaskDecorator().decorate(() -> seen.complete(MDC.getCopyOfContextMap()));
        MDC.put(TRACE_ID, WORKERS);

        decorated.run();

        assertThat(seen.join()).containsEntry(TRACE_ID, CALLERS);
        assertThat(MDC.get(TRACE_ID)).isEqualTo(WORKERS);
    }

    @Test
    void GivenACallerWithNoMdc_WhenADecoratedTaskRunsOnAWorkerWithOne_ThenTheTaskSeesNoneAndTheWorkersIsRestored() {
        CompletableFuture<@Nullable String> seen = new CompletableFuture<>();
        Runnable decorated = new MdcTaskDecorator().decorate(() -> seen.complete(MDC.get(TRACE_ID)));
        MDC.put(TRACE_ID, WORKERS);

        decorated.run();

        assertThat(seen.join()).isNull();
        assertThat(MDC.get(TRACE_ID)).isEqualTo(WORKERS);
    }

    @Test
    void GivenNoProperty_WhenTheContextStarts_ThenSchedulingIsOn() {
        runner.run(context ->
                assertThat(context).hasBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME));
    }

    @Test
    void GivenTheSchedulingPropertyOff_WhenTheContextStarts_ThenSchedulingIsOffAndAsyncStillOn() {
        runner.withPropertyValues(SchedulingConfiguration.SCHEDULING_ENABLED + "=false")
                .run(context -> {
                    assertThat(context)
                            .doesNotHaveBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME);
                    assertThat(context).hasBean(TaskManagementConfigUtils.ASYNC_ANNOTATION_PROCESSOR_BEAN_NAME);
                });
    }

    @Test
    void GivenTheEventRegistrysRetries_WhenSchedulingIsOn_ThenTheyResubmitEveryMinuteAndPurgeEveryHour() {
        String job = EventPublicationRetries.class.getName();

        runnerWithRegistryRetries()
                .run(context -> assertThat(scheduledTasks(context))
                        .isEqualTo(Map.of(
                                job + ".resubmitFailed",
                                        new Schedule("fixed delay", Duration.ZERO, Duration.ofMinutes(1)),
                                job + ".deleteOldCompleted",
                                        new Schedule("fixed delay", Duration.ZERO, Duration.ofHours(1)))));
    }

    @Test
    void GivenTheEventRegistrysRetriesAndTheSchedulingPropertyOff_WhenTheContextStarts_ThenNeitherIsScheduled() {
        runnerWithRegistryRetries()
                .withPropertyValues(SchedulingConfiguration.SCHEDULING_ENABLED + "=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(EventPublicationRetries.class);
                    assertThat(context).doesNotHaveBean(ScheduledTaskHolder.class);
                });
    }

    @Test
    void GivenTheGeocodingSchedule_WhenSchedulingIsOn_ThenItRunsEvery10Seconds() {
        runner.withBean(GeocodeCustomers.class, SchedulingConfigurationTest::idleGeocoding)
                .withBean(GeocodeCustomersSchedule.class)
                .run(context -> assertThat(scheduledTasks(context))
                        .isEqualTo(Map.of(
                                GeocodeCustomersSchedule.class.getName() + ".geocodeDue",
                                new Schedule("fixed delay", Duration.ZERO, Duration.ofSeconds(10)))));
    }

    @Test
    void GivenTheImportPreviewsSweep_WhenSchedulingIsOn_ThenItRunsOnTheHourInIsrael() {
        runner.withBean(ExpireImportPreviews.class, SchedulingConfigurationTest::idleSweep)
                .withBean(ExpireImportPreviewsSchedule.class)
                .run(context -> assertThat(
                                context.getBean(ScheduledTaskHolder.class).getScheduledTasks())
                        .extracting(ScheduledTask::getTask)
                        .singleElement()
                        .isInstanceOfSatisfying(CronTask.class, cron -> {
                            assertThat(cron).hasToString(ExpireImportPreviewsSchedule.class.getName() + ".expireDue");
                            assertThat(cron.getTrigger())
                                    .isEqualTo(new CronTrigger("0 0 * * * *", ZoneId.of("Asia/Jerusalem")));
                        }));
    }

    @Test
    void GivenSchedulingOn_WhenTheSchedulerIsBuilt_ThenItHasTwoThreads() {
        runner.withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
                .run(context -> assertThat(context.getBean(TASK_SCHEDULER, ThreadPoolTaskScheduler.class)
                                .getScheduledThreadPoolExecutor()
                                .getCorePoolSize())
                        .isEqualTo(2));
    }

    @Test
    void GivenPlatformThreads_WhenTheExecutorIsBuilt_ThenItsPoolIsTheNamedLimit() {
        runner.run(context -> {
            ThreadPoolTaskExecutor executor = context.getBean(APPLICATION_TASK_EXECUTOR, ThreadPoolTaskExecutor.class);

            assertThat(executor.getCorePoolSize()).isEqualTo(SchedulingConfiguration.ASYNC_THREADS);
            assertThat(executor.getMaxPoolSize()).isEqualTo(SchedulingConfiguration.ASYNC_THREADS);
        });
    }

    /** The geocoding job on an empty outbox, which the scheduler may run as it starts. */
    private static GeocodeCustomers idleGeocoding() {
        Geocoder noLookUps = new Geocoder() {
            @Override
            public Optional<GeocodeMatch> lookUp(NormalizedAddress address) {
                throw new AssertionError("an empty outbox looks nothing up");
            }

            @Override
            public int forgetUnusedSince(Instant cutoff) {
                throw new AssertionError("the job never forgets");
            }
        };
        GeocodeCustomersChange change = new GeocodeCustomersChange(
                new InMemoryGeocodeRequests(),
                new InMemoryCustomerRepository(),
                () -> {
                    throw new AssertionError("an empty outbox records nothing");
                },
                new AuditLogService(new AppendedAuditRecords()));
        return new GeocodeCustomers(
                noLookUps,
                point -> 0,
                new FixedClock(Instant.parse("2026-12-21T10:00:00Z"), LocalDate.of(2026, 12, 21)),
                change);
    }

    /** The import previews' sweep over no import, which never runs here: its first hour is far off. */
    private static ExpireImportPreviews idleSweep() {
        return new ExpireImportPreviews(new ExpireImportPreviewsChange(
                new InMemoryImportBatchRepository(),
                new FixedClock(Instant.parse("2026-12-21T10:00:00Z"), LocalDate.of(2026, 12, 21)),
                new AuditLogService(new AppendedAuditRecords())));
    }

    /** The kernel's retry job, on registry interfaces that hold no publication. */
    private ApplicationContextRunner runnerWithRegistryRetries() {
        return runner.withBean(IncompleteEventPublications.class, NoIncompletePublications::new)
                .withBean(CompletedEventPublications.class, NoCompletedPublications::new)
                .withBean(EventPublicationRetries.class);
    }

    /** How a task is scheduled: its kind, the wait before its first run, and the time between runs. */
    record Schedule(String kind, Duration first, Duration every) {}

    /**
     * Each scheduled task, named as Spring names a scheduled method, by its class and method, with
     * its schedule. A task that isn't a fixed delay is told apart by its kind, not by a failed cast.
     */
    private static Map<String, Schedule> scheduledTasks(AssertableApplicationContext context) {
        return context.getBean(ScheduledTaskHolder.class).getScheduledTasks().stream()
                .map(ScheduledTask::getTask)
                .collect(Collectors.toMap(
                        Task::toString,
                        task -> task instanceof FixedDelayTask delay
                                ? new Schedule(
                                        "fixed delay", delay.getInitialDelayDuration(), delay.getIntervalDuration())
                                : new Schedule(task.getClass().getSimpleName(), Duration.ZERO, Duration.ZERO)));
    }

    /** A registry with no incomplete publication, which the scheduler may call as it starts. */
    static class NoIncompletePublications implements IncompleteEventPublications {

        @Override
        public void resubmitIncompletePublications(Predicate<EventPublication> filter) {}

        @Override
        public void resubmitIncompletePublicationsOlderThan(Duration duration) {}

        @Override
        public void resubmitIncompletePublications(ResubmissionOptions options) {}
    }

    /** A registry with no completed publication, which the scheduler may call as it starts. */
    static class NoCompletedPublications implements CompletedEventPublications {

        @Override
        public Collection<? extends EventPublication> findAll() {
            return List.of();
        }

        @Override
        public void deletePublications(Predicate<EventPublication> filter) {}

        @Override
        public void deletePublicationsOlderThan(Duration duration) {}
    }

    record Happened() {}

    record Heard(Thread thread, @Nullable Map<String, String> mdc) {}

    /**
     * An asynchronous listener, as a module's listener adapter is (ADR-129). The test reads what it
     * heard through a method, because the bean is a class-based proxy whose own fields are unset.
     */
    static class AsyncListener {

        private final CompletableFuture<Heard> heard = new CompletableFuture<>();

        public CompletableFuture<Heard> heard() {
            return heard;
        }

        @Async
        @EventListener
        public void on(Happened event) {
            heard.complete(new Heard(Thread.currentThread(), MDC.getCopyOfContextMap()));
        }
    }
}
