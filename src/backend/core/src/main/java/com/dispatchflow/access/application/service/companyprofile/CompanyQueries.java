package com.dispatchflow.access.application.service.companyprofile;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.access.application.port.out.AccessViews;
import com.dispatchflow.access.application.port.out.CompanyView;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The company settings page's query (FR-125, FR-184).
 *
 * <p>A Driver whose other roles allow no more reads only the company's name (the permission matrix,
 * "Read the company's settings"); how the view leaves out the rest is decided when the company
 * settings page is built.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class CompanyQueries {

    private final AccessViews views;

    /**
     * Creates the query class.
     *
     * @param views the read models Access's screens read
     */
    public CompanyQueries(AccessViews views) {
        this.views = views;
    }

    /**
     * The company's details, with the version the next change sends as {@code If-Match} (BR-76). The
     * migration creates the one profile (#182), so the settings page opens with the company's
     * current values for the Admin to change: the screen changes the profile, it does not create
     * it, and every change sends {@code If-Match} with the version this query returns.
     *
     * <p>To Be Implemented.
     *
     * @param actor the signed-in user acting
     * @return the company's details; the migration creates the profile, so a built query always
     *     answers it
     */
    public Optional<CompanyView> details(Actor actor) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
