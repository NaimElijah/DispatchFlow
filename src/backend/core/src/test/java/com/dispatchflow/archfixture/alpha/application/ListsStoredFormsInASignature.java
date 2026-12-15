package com.dispatchflow.archfixture.alpha.application;

import com.dispatchflow.archfixture.alpha.domain.mapping.StoredAlphaLine;
import java.util.List;

/**
 * Rule: a port that names a stored form only inside a type argument still leaks it out of the
 * persistence adapter, as a query port returning its stored forms would (ADR-178).
 */
public interface ListsStoredFormsInASignature {

    /**
     * The lines, as their stored forms.
     *
     * @return every line
     */
    List<StoredAlphaLine> lines();
}
