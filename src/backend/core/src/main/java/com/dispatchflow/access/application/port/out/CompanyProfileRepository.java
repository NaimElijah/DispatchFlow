package com.dispatchflow.access.application.port.out;

import com.dispatchflow.access.domain.companyprofile.CompanyProfile;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * Where the company's one profile is kept (DL §3.6, §4.1). It has no ID, because there is one.
 */
public interface CompanyProfileRepository {

    /**
     * The company's profile. The migration creates the one profile (#182), so it is always present
     * in production; only a test that deletes the row sees it empty.
     *
     * @return the profile, or empty only when a test has deleted the migrated row
     */
    Optional<CompanyProfile> get();

    /**
     * Stores a profile that is not yet stored. The migration creates the one profile (#182), so no
     * production code calls this; only a test that deletes the migrated row uses it to put one back.
     *
     * @param profile the new profile, never saved
     * @throws StaleVersion when a profile was stored after {@link #get} read none (BR-76)
     */
    void add(CompanyProfile profile);

    /**
     * Stores the changed profile with a version check (DL §3.6, BR-76).
     *
     * @param profile the changed profile
     * @throws StaleVersion when the stored profile is no longer at the version it was loaded at
     */
    void save(CompanyProfile profile);
}
