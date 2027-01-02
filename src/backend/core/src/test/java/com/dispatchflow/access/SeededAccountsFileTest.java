package com.dispatchflow.access;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.access.application.api.ActorRole;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.account.EmailAddress;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The shared list of seeded accounts holds values Access accepts when its seed stores an account per
 * entry (ADR-133, ADR-147): each entry's ID, roles, address and language, no ID or address twice,
 * and addresses on the reserved {@code .test} domain alone, so no real person's address is ever
 * seeded.
 */
class SeededAccountsFileTest {

    private static final String PREFIX = "dispatchflow.seeded-accounts.";
    private static final Set<String> PARTS = Set.of("id", "roles", "address", "language");
    private static final Properties LIST = new Properties();

    @BeforeAll
    static void readTheList() throws IOException {
        try (InputStream file = SeededAccountsFileTest.class.getResourceAsStream("/seeded-accounts.properties")) {
            assertThat(file).as("seeded-accounts.properties").isNotNull();
            LIST.load(file);
        }
    }

    private static Set<String> entryNames() {
        return LIST.stringPropertyNames().stream()
                .map(name -> name.substring(PREFIX.length(), name.lastIndexOf('.')))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String readProperty(String entry, String part) {
        return LIST.getProperty(PREFIX + entry + "." + part);
    }

    @Test
    void GivenTheList_WhenItsPropertiesAreRead_ThenEachIsAnEntrysIdRolesAddressOrLanguage() {
        assertThat(LIST.stringPropertyNames()).allSatisfy(name -> {
            assertThat(name).startsWith(PREFIX);
            assertThat(PARTS).contains(name.substring(name.lastIndexOf('.') + 1));
        });
        assertThat(entryNames()).contains("admin", "dispatcher", "driver");
        assertThat(entryNames())
                .allSatisfy(entry -> assertThat(PARTS)
                        .allSatisfy(part -> assertThat(readProperty(entry, part))
                                .as("%s's %s", entry, part)
                                .isNotBlank()));
    }

    @Test
    void GivenEachEntry_WhenItsValuesAreParsed_ThenAccessAcceptsEveryOne() {
        assertThat(entryNames()).allSatisfy(entry -> {
            UUID.fromString(readProperty(entry, "id"));
            Arrays.stream(readProperty(entry, "roles").split(","))
                    .map(String::strip)
                    .forEach(ActorRole::valueOf);
            assertThat(EmailAddress.parse(readProperty(entry, "address")).value())
                    .endsWith(".test");
            Language.valueOf(readProperty(entry, "language"));
        });
    }

    @Test
    void GivenTheEntries_WhenTheirIdsAndAddressesAreCompared_ThenNoneRepeats() {
        assertThat(entryNames().stream().map(entry -> readProperty(entry, "id")).toList())
                .doesNotHaveDuplicates();
        assertThat(entryNames().stream()
                        .map(entry -> readProperty(entry, "address"))
                        .toList())
                .doesNotHaveDuplicates();
    }
}
