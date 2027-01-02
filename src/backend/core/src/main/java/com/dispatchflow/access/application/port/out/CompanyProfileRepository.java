package com.dispatchflow.access.application.port.out;

import com.dispatchflow.access.domain.companyprofile.CompanyProfile;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * Where the company's one profile is kept (DL §3.6, §4.1). It has no ID, because there is one.
 */
public interface CompanyProfileRepository {

    /**
     * The company's one profile. The migration creates it, so it is present in every environment; a
     * read that finds none is damaged state, which {@code CompanyService} treats as a defect, not a
     * refusal.
     *
     * @return the one profile, or empty when no row is stored under its key
     */
    Optional<CompanyProfile> find();

    /**
     * Stores a profile under the one key, as a first save. The migration creates the one profile,
     * so no production code calls this; tests use it to store a profile of their own.
     *
     * @param profile the new profile, never saved before
     * @throws StaleVersion when a profile is already stored under the one key (BR-76)
     */
    void add(CompanyProfile profile);

    /**
     * Stores the changed profile with a version check (DL §3.6, BR-76).
     *
     * @param profile the changed profile
     * @throws StaleVersion when the stored profile is no longer at the version it was loaded at, or
     *     the save deadlocks or times out waiting for another writer's lock
     */
    void save(CompanyProfile profile);
}
