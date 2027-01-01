package com.dispatchflow.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dispatchflow.shared.SharedKernelError.PriorityOutOfRange;
import org.junit.jupiter.api.Test;

class RuleViolationTest {

    @Test
    void GivenAValueItsRuleAccepts_WhenBuiltInAField_ThenTheValueIsReturned() {
        assertThat(RuleViolation.buildOrRefuseField("priority", () -> Priority.of(2)))
                .isEqualTo(Priority.of(2));
    }

    @Test
    void GivenAValueItsRuleRefuses_WhenBuiltInAField_ThenTheSameErrorNamesTheField() {
        assertThatThrownBy(() -> RuleViolation.buildOrRefuseField("priority", () -> Priority.of(9)))
                .isInstanceOfSatisfying(RuleViolation.class, refused -> {
                    assertThat(refused.error()).isEqualTo(new PriorityOutOfRange(9));
                    assertThat(refused.field()).contains("priority");
                    // The message can reach a log, so it stays the code alone.
                    assertThat(refused).hasMessage("PRIORITY_OUT_OF_RANGE");
                    assertThat(refused).hasCauseInstanceOf(RuleViolation.class);
                });
    }

    @Test
    void GivenAValueItsRuleRefuses_WhenBuiltInNoField_ThenTheRefusalNamesNone() {
        assertThatThrownBy(() -> Priority.of(9))
                .isInstanceOfSatisfying(
                        RuleViolation.class,
                        refused -> assertThat(refused.field()).isEmpty());
    }

    @Test
    void GivenAFailureThatIsNotARefusal_WhenBuiltInAField_ThenItPassesThroughUnchanged() {
        StoredStateInvalid damaged = new StoredStateInvalid(Version.class, "a version is never below zero");

        assertThatThrownBy(() -> RuleViolation.buildOrRefuseField("version", () -> {
                    throw damaged;
                }))
                .isSameAs(damaged);
    }
}
