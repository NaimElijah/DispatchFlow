package com.dispatchflow.fleet;

import com.dispatchflow.fleet.application.service.FleetFactsService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Fleet's use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a throwing body is never wired (ADR-119 decision 4), but as below. {@code @Import} lets Spring
 * call each constructor, so none is written twice: no {@code @Bean} method and no scan. It stays
 * package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@code FleetFactsService} is wired before its bodies are built, because Planning's daily solve
 * takes it (ADR-187 decision 9): each unbuilt body still throws, and #210 builds them without
 * touching this list.
 */
@Configuration(proxyBeanMethods = false)
@Import(FleetFactsService.class)
class FleetConfiguration {}
