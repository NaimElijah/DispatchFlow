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
 * They find the contract from the core's folder, which Maven's Surefire names in {@value
 * #MAVEN_BASEDIR}, so they hold whatever folder the build starts in.
 */
class OptimizationApiExamplesTest {

    /** The system property Surefire sets to the module's folder. */
    private static final String MAVEN_BASEDIR = "basedir";

    private static final String CONTRACT_FROM_THE_CORE = "../../../contracts/optimization-api/v1/openapi.yaml";
    private static final JsonMapper CLIENT_MAPPER = OptimizerJson.mapper();

    /** Every example of a 200 answer, and the outcome kind it names. */
    private static final Map<String, Class<? extends SolveOutcome>> ANSWER_EXAMPLES = Map.of(
            "solved", Solved.class,
            "solvedWithADrop", Solved.class,
            "rejected", Rejected.class,
            "failed", Failed.class);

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

    static Stream<Arguments> answerExamples() {
        return ANSWER_EXAMPLES.entrySet().stream().map(example -> Arguments.of(example.getKey(), example.getValue()));
    }

    @Test
    void GivenTheContractsAnswerExamples_WhenListed_ThenTheyAreExactlyTheOnesTheseTestsRead() throws Exception {
        Map<String, Object> examples = at(solve(), "responses", "200", "content", "application/json", "examples");

        assertThat(examples.keySet()).containsExactlyInAnyOrderElementsOf(ANSWER_EXAMPLES.keySet());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answerExamples")
    void GivenAnAnswerExample_WhenReadAsAnOutcome_ThenItIsTheKindItNames(String name, Class<?> kind) throws Exception {
        String example =
                json(at(solve(), "responses", "200", "content", "application/json", "examples", name, "value"));

        assertThat(CLIENT_MAPPER.readValue(example, SolveOutcome.class)).isInstanceOf(kind);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answerExamples")
    void GivenAnAnswerExample_WhenReadAndWrittenBack_ThenItIsTheSameAnswer(String name, Class<?> kind)
            throws Exception {
        String example =
                json(at(solve(), "responses", "200", "content", "application/json", "examples", name, "value"));

        SolveOutcome answer = CLIENT_MAPPER.readValue(example, SolveOutcome.class);

        JSONAssert.assertEquals(example, CLIENT_MAPPER.writeValueAsString(answer), JSONCompareMode.STRICT);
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
        try (Reader contract = Files.newBufferedReader(contract(), StandardCharsets.UTF_8)) {
            Map<String, Object> document = new Yaml().load(contract);
            return at(document, "paths", "/v1/solve", "post");
        }
    }

    /** The contract's file, found from the core's folder as Maven names it. */
    private static Path contract() {
        String basedir = System.getProperty(MAVEN_BASEDIR);
        assertThat(basedir)
                .as(
                        "the system property %s, which Maven's Surefire sets to src/backend/core; outside Maven, set it"
                                + " to that folder",
                        MAVEN_BASEDIR)
                .isNotNull();
        Path contract = Path.of(basedir).resolve(CONTRACT_FROM_THE_CORE).normalize();
        assertThat(contract)
                .as("the optimization API's contract, %s from %s", CONTRACT_FROM_THE_CORE, basedir)
                .isRegularFile();
        return contract;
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
