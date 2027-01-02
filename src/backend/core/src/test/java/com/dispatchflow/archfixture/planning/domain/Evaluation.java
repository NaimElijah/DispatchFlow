package com.dispatchflow.archfixture.planning.domain;

/**
 * An Evaluation only the optimizer adapter may build; it and its nested types may use each other.
 */
public final class Evaluation {

    private Evaluation() {}

    /**
     * Creates an evaluation; from outside this type, only the optimizer adapter may call this.
     *
     * @return a new evaluation
     */
    public static Evaluation of() {
        return new Evaluation();
    }

    /**
     * Creates an evaluation through {@link #of}, which the type itself may call.
     *
     * @return a new evaluation
     */
    public static Evaluation accepted() {
        return of();
    }

    static Evaluation throughTheBuilder() {
        return Builder.build();
    }

    /** A nested type with a visible constructor and two public factories: all three are holes. */
    public static final class Builder {

        /** Creates the builder from anywhere, which the constructor rule refuses. */
        public Builder() {}

        /**
         * Creates an evaluation through {@code Evaluation.of()}. The rule also flags a call to this
         * from outside {@code Evaluation}, unless the optimizer adapter makes it.
         *
         * @return a new evaluation
         */
        public static Evaluation build() {
            return Evaluation.of();
        }

        /**
         * Creates an evaluation through the private constructor, which a nested type can reach.
         *
         * @return a new evaluation
         */
        public static Evaluation construct() {
            return new Evaluation();
        }
    }
}
