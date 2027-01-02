package com.dispatchflow.architecture.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link CheckedValues} reads the values a column is compared with, in each shape PostgreSQL
 * prints, and refuses a use of the column it can't read.
 */
class CheckedValuesTest {

    private static final String NAME = "plan_drop_pin_has_one_target";
    private static final String TABLE = "planning.plan_drop";
    private static final Set<String> REASON = Set.of("reason");

    private static Map<String, Set<String>> parse(String definition, Set<String> columns) {
        return CheckedValues.parse(NAME, TABLE, definition, columns);
    }

    @Test
    void GivenAnEqualityWithOneValue_WhenRead_ThenTheValueIsReturned() {
        assertThat(parse("CHECK (((reason = 'PIN_NOT_HONOURED'::text) = (pin_target IS NOT NULL)))", REASON))
                .isEqualTo(Map.of("reason", Set.of("PIN_NOT_HONOURED")));
    }

    /** PostgreSQL prints {@code IN} as {@code = ANY} and {@code NOT IN} as {@code <> ALL}. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (((reason = ANY (ARRAY['SHIFT'::text, 'DEPOT_HOURS'::text])) = (limit_date IS NOT NULL)))",
                "CHECK (((reason <> ALL (ARRAY['SHIFT'::text, 'DEPOT_HOURS'::text])) OR (limit_date IS NOT NULL)))"
            })
    void GivenAListOfValues_WhenRead_ThenEveryValueIsReturned(String definition) {
        assertThat(parse(definition, REASON)).isEqualTo(Map.of("reason", Set.of("SHIFT", "DEPOT_HOURS")));
    }

    /** PostgreSQL prints {@code IS NOT DISTINCT FROM} as {@code NOT (… IS DISTINCT FROM …)}. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (((NOT (reason IS DISTINCT FROM 'CAPACITY'::text)) OR (weight IS NULL)))",
                "CHECK (((reason <> 'CAPACITY'::text) OR (weight IS NOT NULL)))",
                "CHECK (((reason IS NOT DISTINCT FROM 'CAPACITY'::text) OR (weight IS NULL)))"
            })
    void GivenAnInequalityOrADistinctness_WhenRead_ThenTheValueIsReturned(String definition) {
        assertThat(parse(definition, REASON)).isEqualTo(Map.of("reason", Set.of("CAPACITY")));
    }

    @Test
    void GivenTheColumnInSeveralComparisons_WhenRead_ThenTheValuesOfEveryOneAreReturned() {
        assertThat(parse(
                        "CHECK ((((reason = 'CAPACITY'::text) AND (weight IS NOT NULL))"
                                + " OR ((reason = ANY (ARRAY['SHIFT'::text, 'CAPACITY'::text])) AND (weight IS NULL))))",
                        REASON))
                .isEqualTo(Map.of("reason", Set.of("CAPACITY", "SHIFT")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CHECK (((reason IS NULL) = (pin_target IS NULL)))", "CHECK ((reason IS NOT NULL))"})
    void GivenTheColumnOnlyTestedForNull_WhenRead_ThenItNamesNoValue(String definition) {
        assertThat(parse(definition, REASON)).isEqualTo(Map.of("reason", Set.of()));
    }

    /**
     * A partial index's condition and a default, written as the column compared with it, are read as
     * a CHECK is, with no {@code CHECK} around them.
     */
    @ParameterizedTest
    @ValueSource(strings = {"((reason = 'CAPACITY'::text) AND (weight IS NULL))", "reason = 'CAPACITY'::text"})
    void GivenAnIndexConditionOrADefault_WhenRead_ThenItsValueIsReturned(String expression) {
        assertThat(parse(expression, REASON)).isEqualTo(Map.of("reason", Set.of("CAPACITY")));
    }

    /** A default that isn't a plain value, such as a function's result, is refused. */
    @Test
    void GivenADefaultThatIsNoValue_WhenRead_ThenItIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> parse("reason = upper('capacity'::text)", REASON));
    }

    /** An anonymization's CHECK counts the nulls or non-nulls among the columns it clears. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (((state <> 'ANONYMIZED'::text) OR (num_nonnulls(name, reason, phone) = 0)))",
                "CHECK ((num_nulls(reason) = 1))"
            })
    void GivenTheColumnCountedAmongNulls_WhenRead_ThenItNamesNoValue(String definition) {
        assertThat(parse(definition, REASON)).isEqualTo(Map.of("reason", Set.of()));
    }

    @Test
    void GivenTheColumnCountedAmongNullsAndComparedElsewhere_WhenRead_ThenTheComparisonsValueIsReturned() {
        assertThat(parse("CHECK (((reason <> 'GONE'::text) OR (num_nonnulls(reason, phone) = 1)))", REASON))
                .isEqualTo(Map.of("reason", Set.of("GONE")));
    }

    @Test
    void GivenACheckThatDoesntNameTheColumn_WhenRead_ThenTheColumnIsLeftOut() {
        assertThat(parse("CHECK ((weight > 0))", REASON)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (((reason_note = 'A'::text) OR (reason = 'B'::text)))",
                "CHECK (((old_reason = 'A'::text) OR (reason = 'B'::text)))"
            })
    void GivenAColumnWhoseNameHoldsTheColumnsName_WhenRead_ThenOnlyTheColumnItselfIsRead(String definition) {
        assertThat(parse(definition, REASON)).isEqualTo(Map.of("reason", Set.of("B")));
    }

    @Test
    void GivenTheColumnsNameInsideAText_WhenRead_ThenItIsNoUseOfTheColumn() {
        assertThat(parse("CHECK ((note <> 'reason = 1'::text))", REASON)).isEmpty();
    }

    @Test
    void GivenAValueWithAQuoteInIt_WhenRead_ThenTheQuoteIsReturnedOnce() {
        assertThat(parse("CHECK ((reason = 'O''CLOCK'::text))", REASON)).isEqualTo(Map.of("reason", Set.of("O'CLOCK")));
    }

    /** PostgreSQL quotes a name it reserves, such as {@code order}. */
    @Test
    void GivenAQuotedColumnName_WhenRead_ThenItsValueIsReturned() {
        assertThat(parse("CHECK ((\"order\" = 'FIRST'::text))", Set.of("order")))
                .isEqualTo(Map.of("order", Set.of("FIRST")));
    }

    @Test
    void GivenTwoColumnsAskedFor_WhenRead_ThenEachHasItsOwnValues() {
        assertThat(parse(
                        "CHECK (((reason = 'CAPACITY'::text) = (kind = ANY (ARRAY['A'::text, 'B'::text]))))",
                        Set.of("reason", "kind")))
                .isEqualTo(Map.of("reason", Set.of("CAPACITY"), "kind", Set.of("A", "B")));
    }

    /** Each of these names the column in a way whose values can't be read, so none may pass unread. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (\nCASE reason\n    WHEN 'CAPACITY'::text THEN (weight IS NOT NULL)\n    ELSE true\nEND)",
                "CHECK (('CAPACITY'::text = reason))",
                "CHECK ((upper(reason) = 'CAPACITY'::text))",
                "CHECK (((reason)::text = 'CAPACITY'::text))",
                "CHECK ((reason = other_reason))",
                "CHECK ((reason ~~ 'CAP%'::text))",
                "CHECK ((reason = ALL (ARRAY['A'::text])))",
                "CHECK ((reason <> ANY (ARRAY['A'::text])))",
                "CHECK ((reason > 'A'::text))",
                "CHECK ((reason IS DISTINCT FROM other_reason))",
                "CHECK ((num_nonnulls((reason)::text, phone) = 0))",
                "CHECK ((coalesce(reason, 'NONE'::text) <> 'GONE'::text))"
            })
    void GivenAUseOfTheColumnThatIsntAComparisonWithText_WhenRead_ThenItIsRefused(String definition) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> parse(definition, REASON))
                .withMessageContaining(NAME)
                .withMessageContaining(TABLE)
                .withMessageContaining("uses reason");
    }
}
