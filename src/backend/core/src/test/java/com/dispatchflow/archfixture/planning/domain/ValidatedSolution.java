package com.dispatchflow.archfixture.planning.domain;

/** A ValidatedSolution shaped as a record, so anyone may skip of(ValidationReport). */
public record ValidatedSolution(ValidationReport report) {

    /**
     * Creates the solution from its report; any caller may use it (DL §13).
     *
     * @param report the report on the solution
     * @return a new solution
     */
    public static ValidatedSolution of(ValidationReport report) {
        return new ValidatedSolution(report);
    }
}
