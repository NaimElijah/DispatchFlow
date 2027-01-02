package com.dispatchflow.access.application.service.companyprofile;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.IntegrationTest;
import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import java.time.LocalTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Access's {@code Company} as the core wires it: {@code CompanyService} reads the one profile the
 * migration inserts (V16) from PostgreSQL and answers the {@code CompanyFacts} other modules read
 * (ADR-190). One test covers the wiring in {@code AccessConfiguration}'s {@code @Import}, the
 * mapping to {@code CompanyFacts}, and V16's values end to end. {@code CompanyProfilePersistenceIT}
 * restores the migrated row after each of its tests, so the row is intact whatever order the
 * classes run in.
 */
@IntegrationTest
class CompanyServiceIT {

    @Autowired
    private Company company;

    @Test
    void GivenTheMigratedProfile_WhenReadThroughTheWiredCompany_ThenV16sDefaultsComeBack() {
        assertThat(company.getProfile())
                .isEqualTo(new CompanyFacts(
                        "DispatchFlow",
                        CompanyLanguage.HEBREW,
                        LocalTime.of(8, 0),
                        LocalTime.of(20, 0),
                        Optional.empty()));
    }
}
