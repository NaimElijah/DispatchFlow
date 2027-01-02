package com.dispatchflow.access.application.service.companyprofile;

import com.dispatchflow.access.application.api.Company;
import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.access.application.port.out.CompanyProfileRepository;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.companyprofile.CompanyProfile;
import com.dispatchflow.access.domain.companyprofile.DefaultWindow;
import java.time.Duration;
import org.springframework.transaction.annotation.Transactional;

/**
 * Access's implementation of {@code Company}: the company's profile, which Customers &amp; Orders
 * reads a new customer's defaults from, and from which Messaging, once messages are built, reads
 * the name and language of its messages (FR-125, FR-184, FR-349, FR-382, ADR-104). The migration
 * creates the one profile row (ADR-190), so a read that finds none is a defect, not a user-facing
 * refusal.
 */
@Transactional(readOnly = true)
public class CompanyService implements Company {

    private final CompanyProfileRepository companyProfiles;

    /**
     * Creates the service.
     *
     * @param companyProfiles where the company profile is kept
     */
    public CompanyService(CompanyProfileRepository companyProfiles) {
        this.companyProfiles = companyProfiles;
    }

    /**
     * {@inheritDoc}
     *
     * @throws IllegalStateException when the profile row is missing: the migration inserts it, so
     *     its absence is damaged state, not a refusal
     */
    @Override
    public CompanyFacts getProfile() {
        CompanyProfile profile = companyProfiles
                .find()
                .orElseThrow(() -> new IllegalStateException(
                        "the company profile row is missing; migration V16 inserts it under CompanyProfile.KEY"));
        DefaultWindow window = profile.defaultWindow();
        return new CompanyFacts(
                profile.name().value(),
                toCompanyLanguage(profile.language()),
                window.opens(),
                window.closes(),
                profile.defaultServiceTime().map(serviceTime -> Duration.ofSeconds(serviceTime.seconds())));
    }

    /** Maps the domain's language to the one other modules read, so a new constant fails to compile. */
    private static CompanyLanguage toCompanyLanguage(Language language) {
        return switch (language) {
            case HEBREW -> CompanyLanguage.HEBREW;
            case ENGLISH -> CompanyLanguage.ENGLISH;
        };
    }
}
