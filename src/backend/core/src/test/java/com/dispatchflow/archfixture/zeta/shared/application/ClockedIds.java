package com.dispatchflow.archfixture.zeta.shared.application;

import java.util.UUID;

/**
 * Rule 6 binds the kernel's own package, not {@code shared.application} below it, so a port here
 * may use another.
 */
public interface ClockedIds {

    /** The clock the IDs are stamped with. */
    ZetaClock clock();

    /** A new ID. */
    UUID next();
}
