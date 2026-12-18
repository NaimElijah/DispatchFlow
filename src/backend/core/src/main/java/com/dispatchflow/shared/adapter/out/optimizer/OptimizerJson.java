package com.dispatchflow.shared.adapter.out.optimizer;

import com.fasterxml.jackson.annotation.JsonInclude;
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
 */
public final class OptimizerJson {

    private OptimizerJson() {}

    /**
     * Creates the mapper.
     *
     * @return a new mapper, as the generated client's but leaving out an optional field with no value
     */
    public static JsonMapper mapper() {
        return ApiClient.createDefaultMapper(null)
                .rebuild()
                .changeDefaultPropertyInclusion(inclusion -> inclusion.withValueInclusion(JsonInclude.Include.NON_NULL))
                .build();
    }
}
