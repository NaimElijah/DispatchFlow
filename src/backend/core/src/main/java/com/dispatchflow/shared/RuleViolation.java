package com.dispatchflow.shared;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * Thrown when a domain method or value refuses, carrying the one named error that says why (DL
 * §3.8). Where every refusal must be listed at once, {@link RuleViolations} is thrown instead.
 *
 * <p>The message is the error's code alone, because the exception can reach a log and an error's
 * fields are for the response.
 *
 * <p>A refusal of a text or a phone names no field by itself, because several fields of one form can
 * hold the same kind of value. The use case that builds the value knows which field it is, and names
 * it through {@link #buildOrRefuseField} (ADR-215).
 */
public final class RuleViolation extends RuntimeException {

    private final DomainError error;
    private final @Nullable String field;

    /**
     * Creates the refusal, which names no field.
     *
     * @param error the named error
     */
    public RuleViolation(DomainError error) {
        super(Objects.requireNonNull(error, "error").code());
        this.error = error;
        this.field = null;
    }

    private RuleViolation(RuleViolation refused, String field) {
        super(refused.getMessage(), refused);
        this.error = refused.error;
        this.field = field;
    }

    /**
     * Builds a value from one field of a request, naming the field in the refusal when the value is
     * refused.
     *
     * @param field the name of the request's property that holds the value, such as {@code
     *     recipientName}; never the value itself, since the answer carries it
     * @param build the code that builds the value
     * @param <T> what is built
     * @return what {@code build} returned
     * @throws RuleViolation when {@code build} throws one: the same error, naming the field, with the
     *     refusal as its cause
     */
    public static <T> T buildOrRefuseField(String field, Supplier<T> build) {
        Objects.requireNonNull(field, "field");
        try {
            return build.get();
        } catch (RuleViolation refused) {
            throw new RuleViolation(refused, field);
        }
    }

    /**
     * The named error.
     *
     * @return the error this refusal carries
     */
    public DomainError error() {
        return error;
    }

    /**
     * The field whose value was refused.
     *
     * @return the name given to {@link #buildOrRefuseField}, or empty when the refusal names no
     *     field
     */
    public Optional<String> field() {
        return Optional.ofNullable(field);
    }
}
