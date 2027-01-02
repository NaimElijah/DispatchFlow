package com.dispatchflow.access.application.service.companyprofile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.access.application.api.CompanyFacts;
import com.dispatchflow.access.application.api.CompanyLanguage;
import com.dispatchflow.access.application.port.out.CompanyProfileRepository;
import com.dispatchflow.access.domain.Language;
import com.dispatchflow.access.domain.companyprofile.CompanyName;
import com.dispatchflow.access.domain.companyprofile.CompanyProfile;
import com.dispatchflow.access.domain.companyprofile.DefaultServiceTime;
import com.dispatchflow.access.domain.companyprofile.DefaultWindow;
import java.time.Duration;
import java.time.LocalTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@link CompanyService} against an in-memory {@link CompanyProfileRepository}: it maps the stored
 * profile to {@link CompanyFacts}, and fails loudly when the migration's one row is missing
 * (ADR-190).
 */
class CompanyServiceTest {

    private static final CompanyName NAME = new CompanyName("DispatchFlow");
    private static final DefaultWindow EIGHT_TO_EIGHT = new DefaultWindow(LocalTime.of(8, 0), LocalTime.of(20, 0));

    private final InMemoryCompanyProfiles profiles = new InMemoryCompanyProfiles();
    private final CompanyService service = new CompanyService(profiles);

    @Test
    void GivenNoProfileRow_WhenProfileIsRead_ThenItFailsNamingTheMissingRow() {
        assertThatThrownBy(service::getProfile)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("company profile row is missing")
                .hasMessageContaining("CompanyProfile.KEY")
                .hasMessageContaining("V16");
    }

    @Test
    void GivenAProfileWithoutAServiceTime_WhenRead_ThenTheFactsHaveNone() {
        profiles.store(CompanyProfile.create(NAME, Language.HEBREW, EIGHT_TO_EIGHT));

        assertThat(service.getProfile().defaultServiceTime()).isEmpty();
    }

    @Test
    void GivenAStoredProfile_WhenRead_ThenTheFactsCarryItsNameAndWindow() {
        profiles.store(CompanyProfile.create(NAME, Language.HEBREW, EIGHT_TO_EIGHT));

        CompanyFacts facts = service.getProfile();

        assertThat(facts.name()).isEqualTo("DispatchFlow");
        assertThat(facts.defaultWindowOpens()).isEqualTo(LocalTime.of(8, 0));
        assertThat(facts.defaultWindowCloses()).isEqualTo(LocalTime.of(20, 0));
    }

    @Test
    void GivenAProfileWithAServiceTime_WhenRead_ThenTheFactsCarryItAsADuration() {
        CompanyProfile profile = CompanyProfile.create(NAME, Language.HEBREW, EIGHT_TO_EIGHT);
        profile.changeDefaultServiceTime(new DefaultServiceTime(240));
        profiles.store(profile);

        assertThat(service.getProfile().defaultServiceTime()).contains(Duration.ofSeconds(240));
    }

    @Test
    void GivenAHebrewProfile_WhenRead_ThenItsLanguageIsHebrew() {
        profiles.store(CompanyProfile.create(NAME, Language.HEBREW, EIGHT_TO_EIGHT));

        assertThat(service.getProfile().language()).isEqualTo(CompanyLanguage.HEBREW);
    }

    @Test
    void GivenAnEnglishProfile_WhenRead_ThenItsLanguageIsEnglish() {
        profiles.store(CompanyProfile.create(NAME, Language.ENGLISH, EIGHT_TO_EIGHT));

        assertThat(service.getProfile().language()).isEqualTo(CompanyLanguage.ENGLISH);
    }

    /** An in-memory stand-in for the one profile row the migration creates. */
    private static final class InMemoryCompanyProfiles implements CompanyProfileRepository {

        private Optional<CompanyProfile> profile = Optional.empty();

        void store(CompanyProfile stored) {
            this.profile = Optional.of(stored);
        }

        @Override
        public Optional<CompanyProfile> find() {
            return profile;
        }

        @Override
        public void add(CompanyProfile added) {
            this.profile = Optional.of(added);
        }

        @Override
        public void save(CompanyProfile saved) {
            this.profile = Optional.of(saved);
        }
    }
}
