package com.dispatchflow.access.adapter.in.job;

import com.dispatchflow.StandInOnly;
import com.dispatchflow.StandInProfiles;
import com.dispatchflow.access.application.service.account.SeedAccounts;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.EmailAddress;
import com.dispatchflow.access.domain.account.Role;
import com.dispatchflow.access.domain.account.RoleSet;
import com.dispatchflow.audit.application.api.CallContext;
import com.dispatchflow.shared.AccountId;
import com.dispatchflow.shared.PersonalData;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stores the shared list's seeded accounts each time the core starts, under exactly {@code dev} or
 * exactly {@code test} ({@link StandInOnly}, ADR-133). Under any other mix of profiles that imports
 * the list, {@code web.security}'s guard refuses to boot first (guard 1).
 *
 * <p>It is an {@link ApplicationRunner} because that is where Spring Boot runs a startup task:
 * after the context has started and before the core counts as ready to take traffic, and a runner
 * that throws fails the start. A lifecycle callback would run inside the context's own start, which
 * Boot's guidance steers startup tasks away from.
 *
 * <p>It reads all four parts of each entry itself: the stand-in session in {@code web} binds only
 * the IDs and roles, and no module may use {@code web} (ADR-147 decision 1). The entries go to
 * {@link SeedAccounts} in the order of their names, under one server step's trace. The trigger
 * holds no transaction and no port.
 */
@Component
@StandInOnly
class SeedAccountsAtStartup implements ApplicationRunner {

    /** The server step's name, which each account's audit record carries as its operation. */
    static final String STEP = "seedAccounts";

    private static final Logger log = LoggerFactory.getLogger(SeedAccountsAtStartup.class);

    private final SeedAccounts seedAccounts;
    private final Environment environment;

    /**
     * Creates the trigger.
     *
     * @param seedAccounts the use case that stores the entries
     * @param environment where the shared list was imported
     */
    SeedAccountsAtStartup(SeedAccounts seedAccounts, Environment environment) {
        this.seedAccounts = Objects.requireNonNull(seedAccounts, "seedAccounts");
        this.environment = Objects.requireNonNull(environment, "environment");
    }

    /**
     * Stores every entry whose ID no account has yet.
     *
     * @param arguments the core's arguments, which the seed doesn't read
     * @throws org.springframework.boot.context.properties.bind.BindException when an entry lacks a
     *     part or names an unknown role or language
     * @throws com.dispatchflow.shared.RuleViolation with Access's {@code InvalidEmail} for an
     *     address that doesn't parse, or what {@link SeedAccounts#seed} throws
     * @throws IllegalStateException what {@link SeedAccounts#seed} throws for a wrong list
     */
    @Override
    public void run(ApplicationArguments arguments) {
        List<SeedAccounts.Entry> entries = listed();
        List<AccountId> stored = seedAccounts.seed(entries, CallContext.serverStep(STEP, TraceIds.fresh()));
        // Counts only: the entries hold addresses, which never enter a log (NFR-19).
        log.info("Seeded accounts stored={} listed={}", stored.size(), entries.size());
    }

    private List<SeedAccounts.Entry> listed() {
        Map<String, ListedEntry> byName = Binder.get(environment)
                .bind(StandInProfiles.SEEDED_ACCOUNTS, Bindable.mapOf(String.class, ListedEntry.class))
                .orElse(Map.of());
        return new TreeMap<>(byName).values().stream().map(ListedEntry::entry).toList();
    }

    /**
     * One entry as the list writes it. It holds an address, so it prints redacted (NFR-19).
     *
     * @param id the account's fixed ID
     * @param roles its roles
     * @param address the address it signs in with, as written
     * @param language its interface language
     */
    record ListedEntry(UUID id, Set<Role> roles, String address, Language language) implements PersonalData {

        /** Checks every part is present, so a missing one fails the binding. */
        ListedEntry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(roles, "roles");
            Objects.requireNonNull(address, "address");
            Objects.requireNonNull(language, "language");
        }

        /** The entry as the use case takes it; the domain refuses an address that doesn't parse. */
        SeedAccounts.Entry entry() {
            return new SeedAccounts.Entry(AccountId.of(id), RoleSet.of(roles), EmailAddress.parse(address), language);
        }

        /**
         * A form that hides the address.
         *
         * @return {@code ListedEntry[redacted]}
         */
        @Override
        public String toString() {
            return "ListedEntry[redacted]";
        }
    }
}
