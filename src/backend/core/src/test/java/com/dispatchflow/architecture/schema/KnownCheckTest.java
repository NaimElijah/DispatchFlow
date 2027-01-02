package com.dispatchflow.architecture.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link KnownCheck} reads each shape PostgreSQL prints a {@code *_known} CHECK in, and only those. */
class KnownCheckTest {

    private static final String NAME = "plan_status_known";
    private static final String TABLE = "planning.plan";

    @Test
    void GivenAListOfValuesOnOneColumn_WhenParsed_ThenTheColumnAllowsExactlyThem() {
        KnownCheck check = KnownCheck.parse(
                NAME, TABLE, "CHECK ((status = ANY (ARRAY['DRAFT'::text, 'READY'::text, 'PUBLISHED'::text])))");

        assertThat(check.name()).isEqualTo(NAME);
        assertThat(check.table()).isEqualTo(TABLE);
        assertThat(check.allowedValues()).isEqualTo(Map.of("status", Set.of("DRAFT", "READY", "PUBLISHED")));
    }

    @Test
    void GivenTwoColumnsJoinedByAnd_WhenParsed_ThenEachColumnAllowsItsOwnList() {
        KnownCheck check = KnownCheck.parse(
                "plan_redo_locks_known",
                "planning.plan_redo",
                "CHECK (((lock_before = ANY (ARRAY['WHOLE_ROUTE'::text, 'STOP_SEQUENCE'::text]))"
                        + " AND (lock_after = ANY (ARRAY['WHOLE_ROUTE'::text]))))");

        assertThat(check.allowedValues())
                .isEqualTo(Map.of(
                        "lock_before", Set.of("WHOLE_ROUTE", "STOP_SEQUENCE"),
                        "lock_after", Set.of("WHOLE_ROUTE")));
    }

    @Test
    void GivenThreeColumnsJoinedByAnd_WhenParsed_ThenEachColumnAllowsItsOwnList() {
        KnownCheck check = KnownCheck.parse(
                NAME,
                TABLE,
                "CHECK ((((status = 'A'::text) AND (kind = ANY (ARRAY['B'::text, 'C'::text])))"
                        + " AND (cause = 'D'::text)))");

        assertThat(check.allowedValues())
                .isEqualTo(Map.of("status", Set.of("A"), "kind", Set.of("B", "C"), "cause", Set.of("D")));
    }

    /** PostgreSQL prints {@code IN} with one value as a plain equality. */
    @Test
    void GivenOneValue_WhenParsed_ThenTheColumnAllowsOnlyIt() {
        KnownCheck check = KnownCheck.parse(NAME, TABLE, "CHECK ((status = 'DRAFT'::text))");

        assertThat(check.allowedValues()).isEqualTo(Map.of("status", Set.of("DRAFT")));
    }

    /** PostgreSQL quotes a column whose name is a keyword, such as {@code position}. */
    @Test
    void GivenAQuotedColumn_WhenParsed_ThenItsNameIsReadWithoutTheQuotes() {
        KnownCheck check = KnownCheck.parse(NAME, TABLE, "CHECK ((\"position\" = ANY (ARRAY['A'::text, 'B'::text])))");

        assertThat(check.allowedValues()).containsOnlyKeys("position");
    }

    /** A CHECK added before its table's rows are validated still refuses every new write. */
    @Test
    void GivenACheckNotYetValidated_WhenParsed_ThenItsListIsReadAsAValidatedOneIs() {
        KnownCheck check =
                KnownCheck.parse(NAME, TABLE, "CHECK ((status = ANY (ARRAY['A'::text, 'B'::text]))) NOT VALID");

        assertThat(check.allowedValues()).isEqualTo(Map.of("status", Set.of("A", "B")));
    }

    @Test
    void GivenAValueHoldingAQuote_WhenParsed_ThenTheDoubledQuoteIsReadAsOne() {
        KnownCheck check = KnownCheck.parse(NAME, TABLE, "CHECK ((status = ANY (ARRAY['IT''S'::text, 'B'::text])))");

        assertThat(check.allowedValues()).isEqualTo(Map.of("status", Set.of("IT'S", "B")));
    }

    @Test
    void GivenNoColumn_WhenACheckIsBuilt_ThenItIsRefused() {
        assertThatIllegalArgumentException().isThrownBy(() -> new KnownCheck(NAME, TABLE, Map.of()));
    }

    @Test
    void GivenAColumnWithNoValue_WhenACheckIsBuilt_ThenItIsRefused() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new KnownCheck(NAME, TABLE, Map.of("status", Set.of())))
                .withMessageContaining(NAME);
    }

    /**
     * Each of these either isn't a plain list of text values for each column or lets rows past its
     * list, as {@code NOT ENFORCED} does, so reading only its list would compare the wrong thing.
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "CHECK (((status = ANY (ARRAY['A'::text])) OR (status IS NULL)))",
                "CHECK (((status = 'A'::text) OR (kind = 'B'::text)))",
                "CHECK ((status = 'A'::text)) NO INHERIT",
                "CHECK ((status = 'A'::text)) NOT ENFORCED",
                "CHECK ((status <> 'A'::text))",
                "CHECK ((NOT (status = ANY (ARRAY['A'::text, 'B'::text]))))",
                "CHECK (((status)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying])::text[])))",
                "CHECK (((status = ANY (ARRAY['A'::text])) AND (status = ANY (ARRAY['B'::text]))))",
                "CHECK ((status = ANY (ARRAY['A'::text, upper('b'::text)])))",
                "CHECK ((position >= 0))",
                "UNIQUE (status)",
            })
    void GivenAnotherShape_WhenParsed_ThenItIsRefusedNamingTheConstraint(String definition) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> KnownCheck.parse(NAME, TABLE, definition))
                .withMessageContaining(NAME)
                .withMessageContaining(TABLE)
                .withMessageContaining(definition);
    }
}
