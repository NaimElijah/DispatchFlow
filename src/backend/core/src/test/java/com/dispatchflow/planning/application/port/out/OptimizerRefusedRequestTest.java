package com.dispatchflow.planning.application.port.out;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link OptimizerRefusedRequest}: only a code reaches the log line that names it, never a value the
 * optimizer echoed from the request, such as a place, nor a line break that would forge a line.
 */
class OptimizerRefusedRequestTest {

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"INVALID_REQUEST", "SOLVER_NOT_HELD", "B2"})
    void GivenACode_WhenTheRefusalIsBuilt_ThenItKeepsIt(String code) {
        assertThat(new OptimizerRefusedRequest(code).code()).isEqualTo(code);
    }

    /** A place the optimizer echoed, a line break that would forge a line, and other non-codes. */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "invalid_request", "INVALID REQUEST", "INVALID\nREQUEST", "31.2520,34.7915", "_X"})
    void GivenAValueThatIsNoCode_WhenTheRefusalIsBuilt_ThenItIsRefusedWithoutRepeatingIt(String notACode) {
        assertThatThrownBy(() -> new OptimizerRefusedRequest(notACode))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("the optimizer's refusal code is not a code");
    }

    @Test
    void GivenACodeOfSixtyFiveCharacters_WhenTheRefusalIsBuilt_ThenItIsRefused() {
        assertThatThrownBy(() -> new OptimizerRefusedRequest("A".repeat(65)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
