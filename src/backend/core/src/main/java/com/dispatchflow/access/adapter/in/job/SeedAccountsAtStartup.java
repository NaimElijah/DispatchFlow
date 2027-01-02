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
import com.dispatchflow.shared.RuleViolation;
import com.dispatchflow.shared.adapter.in.web.Problems;
import com.dispatchflow.shared.adapter.in.web.TraceIds;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Stores the shared list's seeded accounts each time the core starts, under exactly {@code dev} or
 * exactly {@code test} ({@link StandInOnly}, ADR-133). Under any other mix of profiles that imports
 * the list, {@code web.security}'s guard refuses to boot first (ADR-133 guard 1).
 *
 * <p>It is an {@link ApplicationRunner} because that is where Spring Boot runs a startup task:
 * once the context has started, when the web server already listens, and before the core reports
 * itself ready (its readiness state); a runner that throws fails the start. A lifecycle callback
 * would run inside the context's own start, which Boot's guidance steers startup tasks away from.
 *
 * <p>It reads all four parts of each entry itself: the stand-in session in {@code web} binds only
 * the IDs and roles, and no module may use {@code web} (ADR-147 decision 1). The entries go to
 * {@link SeedAccounts} in the order of their names, under one server step's trace ID, which its
 * audit records and its log lines both carry (ADR-140 decision 8). The trigger holds no transaction
 * and no port.
 */
@Component
@StandInOnly
class SeedAccountsAtStartup implements ApplicationRunner {

    /** The server step's name, which each account's audit record carries as its operation. */
    static final String STEP = "seedAccounts";

    /** The log line's field for how many accounts this start stored. */
    static final String STORED = "stored";

    /** The log line's field for how many entries the list holds. */
    static final String LISTED = "listed";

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
     * @throws IllegalStateException naming the step's trace ID, with what stopped the seed as its
     *     cause: a {@code BindException} for an entry that lacks a part, or has an ID that is no
     *     UUID or an unknown role or language; an {@code IllegalStateException} when no entry is
     *     listed, though the profile imports the list, or when an entry's address doesn't parse,
     *     naming the entry and its ID; or what {@link SeedAccounts#seed} throws, a refusal after
     *     its record is stored
     */
    @Override
    public void run(ApplicationArguments arguments) {
        String traceId = TraceIds.generate();
        try (MDC.MDCCloseable ignored = MDC.putCloseable(Problems.TRACE_ID, traceId)) {
            List<SeedAccounts.Entry> entries = requireListedEntries();
            List<AccountId> stored = seedAccounts.seed(entries, CallContext.serverStep(STEP, traceId));
            // Counts only: the entries hold addresses, which never enter a log (NFR-19).
            log.atInfo()
                    .addKeyValue(STORED, stored.size())
                    .addKeyValue(LISTED, entries.size())
                    .log("Seeded accounts");
        } catch (RuntimeException stopped) {
            // Spring Boot logs a failed start once this scope has closed, so the message carries the
            // trace ID that a refused entry's audit record holds (ADR-140 decision 8).
            throw new IllegalStateException(
                    "The seed of the seeded accounts stopped the start, trace " + traceId, stopped);
        }
    }

    /** Both profiles that run the trigger import the list, so finding none means the import was lost. */
    private List<SeedAccounts.Entry> requireListedEntries() {
        Map<String, ListedEntry> byName = Binder.get(environment)
                .bind(StandInProfiles.SEEDED_ACCOUNTS, Bindable.mapOf(String.class, ListedEntry.class))
                .orElseThrow(() -> new IllegalStateException("No seeded account is listed under "
                        + StandInProfiles.SEEDED_ACCOUNTS + ", though the active profile imports the list"));
        return new TreeMap<>(byName)
                .entrySet().stream()
                        .map(named -> named.getValue().toSeedEntry(named.getKey()))
                        .toList();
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

        /**
         * The entry as the use case takes it. An address that doesn't parse is a bug in the list,
         * found before the use case runs, as the binding finds a missing part, so no refused record
         * is written for it: {@code SeededAccountsFileTest} parses every listed address.
         *
         * @param name the entry's name on the list, such as {@code driver-2}
         * @return the entry
         * @throws IllegalStateException when its address doesn't parse, naming the entry and its ID
         *     but not the address, which is personal (NFR-19); the domain's refusal is its cause
         */
        SeedAccounts.Entry toSeedEntry(String name) {
            EmailAddress parsed;
            try {
                parsed = EmailAddress.parse(address);
            } catch (RuleViolation refused) {
                throw new IllegalStateException(
                        "The seeded entry " + name + ", account " + id + ", lists an address that doesn't parse",
                        refused);
            }
            return new SeedAccounts.Entry(AccountId.of(id), RoleSet.of(roles), parsed, language);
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
