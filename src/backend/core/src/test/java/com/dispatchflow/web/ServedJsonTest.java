package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one form the API reads a date and an ID in (ADR-212), and the one it writes an instant in
 * (ADR-155 decision 1): UTC with {@code Z}, and no fraction of a second or exactly three digits of
 * one, which is all JavaScript's date format reads.
 */
class ServedJsonTest {

    private final JsonMapper served =
            ServedJson.toStrictBuilder(JsonMapper.builder().build()).build();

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

    /** 23:30 in UTC is already the next day in Israel, so cutting the time off names the wrong day. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"2035-05-07T10:00:00\"",
                "\"2035-05-07T10:00\"",
                "\"2035-05-07T23:30:00Z\"",
                "\"2035-05-07Z\"",
                "\"2035-05-07+03:00\"",
                "\" 2035-05-07 \"",
                "\"2035-5-7\"",
                "\"20350507\"",
                "\"+02035-05-07\"",
                "\"2035-02-30\"",
                "\"\"",
                "[2035, 5, 7]",
                "[]",
                "12910"
            })
    void GivenADateInAnotherForm_WhenRead_ThenItIsRefused(String json) {
        assertThatExceptionOfType(MismatchedInputException.class)
                .isThrownBy(() -> served.readValue(json, LocalDate.class));
    }

    /** A year outside 1 to 9999 is read, because it is a rule that refuses it, with a 422. */
    @ParameterizedTest
    @ValueSource(strings = {"2035-05-07", "2036-02-29", "0000-06-15", "-0001-06-15", "+10000-01-01"})
    void GivenADateInTheContractsForm_WhenRead_ThenItIsThatDate(String date) {
        assertThat(served.readValue('"' + date + '"', LocalDate.class)).isEqualTo(LocalDate.parse(date));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "\"AZTW8AAAcACAAAAAAADerQ==\"",
                "\"1-1-1-1-1\"",
                "\"0194d6f00000700080000000000000dead\"",
                "\"{0194d6f0-0000-7000-8000-00000000dead}\"",
                "\" 0194d6f0-0000-7000-8000-00000000dead \"",
                "\"\"",
                "[]",
                "7"
            })
    void GivenAnIdInAnotherForm_WhenRead_ThenItIsRefused(String json) {
        assertThatExceptionOfType(MismatchedInputException.class).isThrownBy(() -> served.readValue(json, UUID.class));
    }

    /** RFC 9562 has an ID's hexadecimal digits read in either case. */
    @ParameterizedTest
    @ValueSource(strings = {"0194d6f0-0000-7000-8000-00000000dead", "0194D6F0-0000-7000-8000-00000000DEAD"})
    void GivenAnIdInTheContractsForm_WhenRead_ThenItIsThatId(String id) {
        assertThat(served.readValue('"' + id + '"', UUID.class))
                .isEqualTo(new UUID(0x0194d6f0_0000_7000L, 0x8000_00000000deadL));
    }
}
