package com.dispatchflow.shared.adapter.out.optimizer;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The JSON mapper the optimizer client sends and reads with: the generated {@link ApiClient}'s own,
 * which ignores a field an answer adds (the contract's answers are open, ADR-155), and which leaves
 * an optional field out when it has no value.
 *
 * <p>The generator marks a required field that may be null, such as an order's {@code locationIndex},
 * to be written always, and an optional one, such as its {@code pin}, to follow the mapper's default.
 * The generated mapper's default writes {@code null}, which the contract's closed request objects
 * refuse for an optional field ({@code "pin": null} is no pin kind), so this mapper's default leaves
 * it out instead.
 *
 * <p>It writes a decimal plainly, {@code 10} and never {@code 1E+1}: the core keeps factors, rates and
 * quantities in their normal form, which drops trailing zeros into an exponent.
 *
 * <p>It reads an integer only from a JSON integer, as the core's own mapper does ({@code
 * application.properties}): {@code 420.7} or {@code "420"} in an integer field is an answer it can't
 * read, never 420 seconds the optimizer's validator didn't check.
 */
public final class OptimizerJson {

    private OptimizerJson() {}

    /**
     * Creates the mapper.
     *
     * @return a new mapper, as the generated client's but leaving out an optional field with no value,
     *     writing every decimal plainly, and coercing no value into an integer
     */
    public static JsonMapper mapper() {
        return ApiClient.createDefaultMapper(null)
                .rebuild()
                .changeDefaultPropertyInclusion(inclusion -> inclusion.withValueInclusion(JsonInclude.Include.NON_NULL))
                .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .build();
    }
}
