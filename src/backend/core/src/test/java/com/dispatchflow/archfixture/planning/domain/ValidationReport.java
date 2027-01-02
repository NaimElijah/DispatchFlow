package com.dispatchflow.archfixture.planning.domain;

/**
 * A ValidationReport whose constructor is package-private; accepted() shows a type may use its own
 * factory.
 */
public final class ValidationReport {

    ValidationReport() {}

    /**
     * Creates a report; from outside this type, only the optimizer adapter may call this.
     *
     * @return a new report
     */
    public static ValidationReport of() {
        return new ValidationReport();
    }

    /**
     * Creates a report through {@link #of}, which the type itself may call.
     *
     * @return a new report
     */
    public static ValidationReport accepted() {
        return of();
    }
}
