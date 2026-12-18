package com.dispatchflow.access;

import com.dispatchflow.access.application.service.account.AccountsService;
import com.dispatchflow.access.application.service.account.SeedAccounts;
import com.dispatchflow.access.application.service.account.SeedAccountsChange;
import com.dispatchflow.access.application.service.companyprofile.CompanyService;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * Makes Access' use cases beans, TS §2.1's configuration layer (ADR-140 decision 10). A use case
 * and its {@code Change} join this {@code @Import} list in the pull request that builds its body,
 * so a throwing body is never wired (ADR-119 decision 4). {@code @Import} lets Spring call each
 * constructor, so none is written twice: no {@code @Bean} method and no scan. It stays
 * package-private and lists only this module's {@code application.service} classes ({@code
 * ApplicationRules} rule 15).
 *
 * <p>{@link SeedAccounts} is a bean under every profile, as the application layer may not hold a
 * Spring condition; only its trigger, in {@code adapter.in.job}, exists under exactly {@code dev}
 * or exactly {@code test} (ADR-133).
 */
@Configuration(proxyBeanMethods = false)
@Import({AccountsService.class, SeedAccounts.class, SeedAccountsChange.class, CompanyService.class})
class AccessConfiguration {}
