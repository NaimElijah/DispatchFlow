package com.dispatchflow.shared.adapter.out.optimizer;

import static org.assertj.core.api.Assertions.assertThat;

import com.dispatchflow.shared.adapter.out.optimizer.model.DailyRequest;
import com.dispatchflow.shared.adapter.out.optimizer.model.Failed;
import com.dispatchflow.shared.adapter.out.optimizer.model.InvalidRequestProblem;
import com.dispatchflow.shared.adapter.out.optimizer.model.OrderSpec;
import com.dispatchflow.shared.adapter.out.optimizer.model.Problem;
import com.dispatchflow.shared.adapter.out.optimizer.model.Rejected;
import com.dispatchflow.shared.adapter.out.optimizer.model.SolveOutcome;
import com.dispatchflow.shared.adapter.out.optimizer.model.Solved;
import com.dispatchflow.shared.adapter.out.optimizer.model.TimeLimit;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.json.JsonMapper;

/**
 * The generated optimizer client against its contract (ADR-006, ADR-043, NFR-21): the examples that
 * {@code contracts/optimization-api/v1} gives for {@code POST /v1/solve} are read by the generated
 * models, each answer as the kind it names, with the mapper the client sends and reads with. So a
 * generator upgrade or a contract change that breaks them fails here, before a real solve meets it.
 * The tests run from the core's folder, as {@code just core-check} and CI run them.
 */
class OptimizationApiExamplesTest {

    private static final Path CONTRACT = Path.of("../../../contracts/optimization-api/v1/openapi.yaml");
    private static final JsonMapper CLIENT_MAPPER = OptimizerJson.mapper();

    @Test
    void GivenTheRequestExample_WhenReadAndWrittenBack_ThenItIsTheSameRequestWithItsBudgetsKind() throws Exception {
        String example =
                json(at(solve(), "requestBody", "content", "application/json", "examples", "oneOrder", "value"));

        DailyRequest request = CLIENT_MAPPER.readValue(example, DailyRequest.class);

        assertThat(request.getBudget()).isInstanceOf(TimeLimit.class);
        JSONAssert.assertEquals(example, CLIENT_MAPPER.writeValueAsString(request), JSONCompareMode.STRICT);
    }

    @Test
    void GivenAnOrderWithNoCoordinatesAndNoPin_WhenWritten_ThenItsLocationIndexIsNullAndItHasNoPin() throws Exception {
        OrderSpec order = new OrderSpec().locationIndex(null);

        String written = CLIENT_MAPPER.writeValueAsString(order);

        assertThat(CLIENT_MAPPER.readTree(written).has("locationIndex")).isTrue();
        assertThat(CLIENT_MAPPER.readTree(written).get("locationIndex").isNull())
                .isTrue();
        assertThat(CLIENT_MAPPER.readTree(written).has("pin")).isFalse();
    }

    static Stream<Arguments> answerExamples() throws IOException {
        Map<String, Object> examples = at(solve(), "responses", "200", "content", "application/json", "examples");
        return Stream.of(
                        Arguments.of("solved", Solved.class),
                        Arguments.of("rejected", Rejected.class),
                        Arguments.of("failed", Failed.class))
                .peek(kind -> assertThat(examples).containsKey((String) kind.get()[0]));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answerExamples")
    void GivenAnAnswerExample_WhenReadAsAnOutcome_ThenItIsTheKindItNames(String name, Class<?> kind) throws Exception {
        String example =
                json(at(solve(), "responses", "200", "content", "application/json", "examples", name, "value"));

        assertThat(CLIENT_MAPPER.readValue(example, SolveOutcome.class)).isInstanceOf(kind);
    }

    @Test
    void GivenTheInvalidRequestExample_WhenRead_ThenItIsAProblemWithItsCodeAndFields() throws Exception {
        String example = json(at(solve(), "responses", "400", "content", "application/problem+json", "example"));

        InvalidRequestProblem problem = CLIENT_MAPPER.readValue(example, InvalidRequestProblem.class);

        assertThat(problem.getCode()).isEqualTo("INVALID_REQUEST");
        assertThat(problem.getErrors()).isNotEmpty();
    }

    @Test
    void GivenTheRefusalExample_WhenRead_ThenItIsAProblemWithItsCode() throws Exception {
        String example = json(at(solve(), "responses", "422", "content", "application/problem+json", "example"));

        assertThat(CLIENT_MAPPER.readValue(example, Problem.class).getCode()).isEqualTo("UNKNOWN_SOLVER");
    }

    private static Map<String, Object> solve() throws IOException {
        try (Reader contract = Files.newBufferedReader(CONTRACT, StandardCharsets.UTF_8)) {
            Map<String, Object> document = new Yaml().load(contract);
            return at(document, "paths", "/v1/solve", "post");
        }
    }

    /** The value at a path of keys in the contract's YAML, which the test's own constants name. */
    @SuppressWarnings("unchecked") // YAML maps are untyped; each key the test names holds a map.
    private static <T> T at(Map<String, Object> node, String... keys) {
        Object value = node;
        for (String key : keys) {
            assertThat(value).as("the contract's %s", key).isInstanceOf(Map.class);
            value = ((Map<String, Object>) value).get(key);
        }
        assertThat(value).as("the contract's %s", String.join(".", keys)).isNotNull();
        return (T) value;
    }

    private static String json(Object yamlValue) {
        return CLIENT_MAPPER.writeValueAsString(yamlValue);
    }
}
