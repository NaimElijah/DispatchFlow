package com.dispatchflow.liveops;

import com.dispatchflow.liveops.application.service.delivery.ExecutionFactsService;
import com.dispatchflow.liveops.application.service.delivery.StopProgressService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Live Operations' use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A
 * use case and its {@code Change} join this {@code @Import} list in the pull request that builds
 * its body, so a throwing body is never wired (ADR-119 decision 4), but as below. {@code @Import}
 * lets Spring call each constructor, so none is written twice: no {@code @Bean} method and no scan.
 * It stays package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@code ExecutionFactsService} is wired before its bodies are built, because Planning's daily
 * solve takes it (ADR-187 decision 9): each unbuilt body still throws, and the re-optimization's
 * ticket builds them without touching this list. {@code StopProgressService} is wired the same way,
 * because Customers &amp; Orders' order list takes it (ADR-214): its {@code listStatesOn} answers
 * no entry, and its {@code getState} still throws, which nothing calls yet.
 */
@Configuration(proxyBeanMethods = false)
@Import({ExecutionFactsService.class, StopProgressService.class})
class LiveOpsConfiguration {}
