package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

/**
 * The form the API writes an instant in (ADR-155 decision 1): UTC with {@code Z}, and no fraction of a
 * second or exactly three digits of one, which is all JavaScript's date format reads.
 */
class ServedJsonTest {

    private final JsonMapper served =
            ServedJson.strict(JsonMapper.builder().build()).build();

    @ParameterizedTest
    @CsvSource({
        "2027-06-15T05:00:00Z,         2027-06-15T05:00:00Z",
        "2027-06-15T05:00:00.5Z,       2027-06-15T05:00:00.500Z",
        "2027-06-15T05:00:00.120Z,     2027-06-15T05:00:00.120Z",
        "2027-06-15T05:00:00.123456Z,  2027-06-15T05:00:00.123Z",
        "2027-06-15T05:00:00.000456Z,  2027-06-15T05:00:00Z",
        "2027-06-15T08:00:00.5+03:00,  2027-06-15T05:00:00.500Z"
    })
    void GivenAnInstant_WhenItIsWritten_ThenItIsUtcWithNoFractionOrThreeDigits(OffsetDateTime instant, String written) {
        assertThat(served.writeValueAsString(instant)).isEqualTo('"' + written + '"');
    }
}
