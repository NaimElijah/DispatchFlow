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
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The generated optimizer client against its contract (ADR-006, ADR-043, NFR-21): the contract's
 * {@link OptimizationApiExamples} are read by the generated models, each answer as the kind it names,
 * with the mapper the client sends and reads with. So a generator upgrade or a contract change that
 * breaks them fails here, before a real solve meets it.
 */
class OptimizationApiExamplesTest {

    private static final JsonMapper CLIENT_MAPPER = OptimizerJson.mapper();

    /** Every example of a 200 answer, and the outcome kind it names. */
    private static final Map<String, Class<? extends SolveOutcome>> ANSWER_EXAMPLES = Map.of(
            "solved", Solved.class,
            "solvedWithADrop", Solved.class,
            "rejected", Rejected.class,
            "failed", Failed.class);

    static Set<String> requestExamples() throws IOException {
        return OptimizationApiExamples.requestNames();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("requestExamples")
    void GivenARequestExample_WhenReadAndWrittenBack_ThenItIsTheSameRequestWithItsBudgetsKind(String name)
            throws Exception {
        String example = OptimizationApiExamples.request(name);

        DailyRequest request = CLIENT_MAPPER.readValue(example, DailyRequest.class);

        assertThat(request.getBudget()).isInstanceOf(TimeLimit.class);
        // As trees, which tell 45 from 45.0, as the optimizer does and JSONAssert doesn't.
        assertThat(CLIENT_MAPPER.readTree(CLIENT_MAPPER.writeValueAsString(request)))
                .isEqualTo(CLIENT_MAPPER.readTree(example));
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
        assertThat(OptimizationApiExamples.answerNames()).containsExactlyInAnyOrderElementsOf(ANSWER_EXAMPLES.keySet());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answerExamples")
    void GivenAnAnswerExample_WhenReadAsAnOutcome_ThenItIsTheKindItNames(String name, Class<?> kind) throws Exception {
        String example = OptimizationApiExamples.answer(name);

        assertThat(CLIENT_MAPPER.readValue(example, SolveOutcome.class)).isInstanceOf(kind);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answerExamples")
    void GivenAnAnswerExample_WhenReadAndWrittenBack_ThenItIsTheSameAnswer(String name, Class<?> kind)
            throws Exception {
        String example = OptimizationApiExamples.answer(name);

        SolveOutcome answer = CLIENT_MAPPER.readValue(example, SolveOutcome.class);

        JSONAssert.assertEquals(example, CLIENT_MAPPER.writeValueAsString(answer), JSONCompareMode.STRICT);
    }

    @Test
    void GivenTheInvalidRequestExample_WhenRead_ThenItIsAProblemWithItsCodeAndFields() throws Exception {
        String example = OptimizationApiExamples.problem("400");

        InvalidRequestProblem problem = CLIENT_MAPPER.readValue(example, InvalidRequestProblem.class);

        assertThat(problem.getCode()).isEqualTo("INVALID_REQUEST");
        assertThat(problem.getErrors()).isNotEmpty();
    }

    @Test
    void GivenTheRefusalExample_WhenRead_ThenItIsAProblemWithItsCode() throws Exception {
        String example = OptimizationApiExamples.problem("422");

        assertThat(CLIENT_MAPPER.readValue(example, Problem.class).getCode()).isEqualTo("UNKNOWN_SOLVER");
    }
}
