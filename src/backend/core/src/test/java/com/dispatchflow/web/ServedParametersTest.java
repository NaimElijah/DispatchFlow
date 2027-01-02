package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.TypeMismatchException;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

/**
 * Every type but text that the contract's paths, queries and headers carry is read only in its one
 * form (ADR-212).
 * The types come from the generated interfaces, so a parameter of a type {@link #FORMS} doesn't list
 * fails here, instead of being read by Spring's lenient reader.
 */
class ServedParametersTest {

    private static final Map<Class<?>, Forms> FORMS = Map.of(
            LocalDate.class,
                    new Forms("2035-05-07", List.of("2035-05-07Z", "2035-05-07+03:00", " 2035-05-07 ", "+02035-05-07")),
            UUID.class,
                    new Forms(
                            "0194d6f0-0000-7000-8000-00000000dead",
                            List.of("1-1-1-1-1", " 0194d6f0-0000-7000-8000-00000000dead ")),
            Integer.class, new Forms("42", List.of(" 42 ", "+42", "0x2A", "#2A", "042", "42.0", "", "2147483648")));

    @ParameterizedTest(name = "{0}")
    @MethodSource("typesOtherThanText")
    void GivenATypeAParameterCarries_WhenAValueIsBound_ThenOnlyTheContractsFormIsRead(Class<?> type) {
        assertThat(FORMS)
                .as("add the contract's form of %s here and to ServedParameters", type.getName())
                .containsKey(type);
        Forms forms = FORMS.get(type);
        WebDataBinder binder = aBinderAsSpringMvcMakesIt();

        assertThat(binder.convertIfNecessary(forms.contracts(), type)).hasToString(forms.contracts());
        assertThat(forms.others())
                .allSatisfy(other -> assertThatExceptionOfType(TypeMismatchException.class)
                        .as(other)
                        .isThrownBy(() -> binder.convertIfNecessary(other, type)));
    }

    /**
     * A value from anywhere else, such as a cookie or a text part of a form, would escape both sweeps.
     * A file part is the one exception: its bytes go whole to the order file reader, which reads
     * them itself, and no binder converts them, so it carries no form to sweep.
     */
    @Test
    void GivenTheGeneratedOperations_WhenTheirParametersAreRead_ThenEachComesFromAPlaceTheSweepsCover() {
        assertThat(GeneratedOperations.parameters())
                .isNotEmpty()
                .allSatisfy(parameter -> assertThat(Stream.of(
                                        RequestBody.class,
                                        PathVariable.class,
                                        RequestParam.class,
                                        RequestHeader.class,
                                        RequestPart.class)
                                .filter(parameter::isAnnotationPresent))
                        .as("the place of %s in %s", parameter, parameter.getDeclaringExecutable())
                        .hasSize(1))
                .filteredOn(parameter -> parameter.isAnnotationPresent(RequestPart.class))
                .allSatisfy(part -> assertThat(part.getType())
                        .as("a part of a form other than a file, %s", part)
                        .isEqualTo(MultipartFile.class));
    }

    /** Free text may be someone's name, phone or address, and logs keep URLs (NFR-19, ADR-223). */
    @Test
    void GivenTheGeneratedOperations_WhenTheirUrlsAreRead_ThenNoneCarriesFreeText() {
        assertThat(Stream.of(PathVariable.class, RequestParam.class).flatMap(GeneratedOperations::typesTakenFrom))
                .as("send free text in the body of a POST marked @ReadsOnly")
                .isNotEmpty()
                .doesNotContain(String.class);
    }

    private static Stream<Class<?>> typesOtherThanText() {
        return Stream.of(PathVariable.class, RequestParam.class, RequestHeader.class)
                .flatMap(GeneratedOperations::typesTakenFrom)
                .distinct()
                .filter(type -> type != String.class);
    }

    /** With Spring's own lenient readers behind the strict ones, as they are when a request arrives. */
    private static WebDataBinder aBinderAsSpringMvcMakesIt() {
        WebDataBinder binder = new WebDataBinder(null);
        binder.setConversionService(new DefaultFormattingConversionService());
        new ServedParameters().readInTheContractsForm(binder);
        return binder;
    }

    /**
     * How a type is written.
     *
     * @param contracts a value in the contract's form
     * @param others values in forms only a lenient reader takes
     */
    private record Forms(String contracts, List<String> others) {}
}
