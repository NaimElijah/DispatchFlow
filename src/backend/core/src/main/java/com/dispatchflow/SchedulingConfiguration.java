package com.dispatchflow;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.task.ThreadPoolTaskExecutorCustomizer;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on the asynchronous listeners always, and the scheduled jobs unless {@link
 * #SCHEDULING_ENABLED} is off (ADR-140 decision 10). Spring Boot turns on neither by itself.
 * Without {@code @EnableAsync}, an {@code @Async} listener (ADR-129) would run inside the caller's
 * request with no error; Spring Modulith's auto-configuration declares it too, but backs off when
 * the application does, as here. The modules' and the kernel's listeners and jobs rely on this
 * class, and add no {@code @EnableAsync} or {@code @EnableScheduling} of their own.
 *
 * <p>The listeners run on Spring Boot's application executor, capped at {@link #ASYNC_THREADS},
 * with {@link MdcTaskDecorator} copying the caller's MDC, its trace ID included, to each. The proxy
 * is class-based, as Spring Boot's transaction proxy is, so an {@code @Async} bean needs no
 * interface. The scheduled jobs run on {@link #SCHEDULER_THREADS} threads of Spring Boot's scheduler.
 *
 * <p>The cap holds for the platform threads the core runs on. With {@code
 * spring.threads.virtual.enabled} on, Spring Boot builds an unpooled executor instead, whose
 * concurrency limit blocks the submitting thread when reached: the cap, and what happens past it,
 * must be decided again before that property is turned on.
 *
 * <p>The executor's queue stays unbounded (decided on 25 November 2026, ADR-142): a listener's task
 * waits rather than being refused. When a load test (NFR-10) shows the queue growing, bound it and
 * decide what a full queue does.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync(proxyTargetClass = true)
class SchedulingConfiguration {

    /** The property that turns the scheduled jobs off; the integration tests set it false. */
    static final String SCHEDULING_ENABLED = "dispatchflow.scheduling.enabled";

    /**
     * The number of tasks that run at once on Spring Boot's application executor, which runs the
     * asynchronous listeners and Spring MVC's asynchronous request processing. Each listener
     * holds a database connection for its transaction, Hikari's pool holds 10 by default, and the
     * deployed VM has 4 vCPUs (TS §15), so 4 leave the requests their share of the pool.
     */
    static final int ASYNC_THREADS = 4;

    @Bean
    ThreadPoolTaskExecutorCustomizer asyncThreadsCapped() {
        return executor -> {
            executor.setCorePoolSize(ASYNC_THREADS);
            executor.setMaxPoolSize(ASYNC_THREADS);
        };
    }

    /**
     * The number of threads Spring Boot's scheduler runs the jobs on (ADR-213). Spring Boot's
     * default is one. A geocoding run waiting on a hanging geocoder would hold that one for
     * minutes, and so hold up the event registry's retries and Modulith's staleness check; a second
     * thread keeps them running.
     */
    static final int SCHEDULER_THREADS = 2;

    @Bean
    ThreadPoolTaskSchedulerCustomizer schedulerThreads() {
        return scheduler -> scheduler.setPoolSize(SCHEDULER_THREADS);
    }

    @Bean
    TaskDecorator mdcTaskDecorator() {
        return new MdcTaskDecorator();
    }

    /** Turns on the scheduled jobs, unless {@link #SCHEDULING_ENABLED} is false. */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = SCHEDULING_ENABLED, matchIfMissing = true)
    static class Schedules {}
}
