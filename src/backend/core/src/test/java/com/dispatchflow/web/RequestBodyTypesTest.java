package com.dispatchflow.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.dispatchflow.shared.adapter.in.web.ProblemItem;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.web.bind.annotation.RequestBody;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Every field of every request body, sent as each other JSON type (NFR-56, ADR-212).
 *
 * <p>The bodies come from the generated interfaces, so a new operation is covered with no new test. A
 * field of a type {@link #SCALARS} doesn't list fails here, until its form is added.
 */
class RequestBodyTypesTest {

    private static final JsonMapper JSON = JsonMapper.shared();

    /**
     * One value of each JSON type, and the texts a lenient reader takes for another type. Null is left
     * out: the contract lets a request send it for an optional field.
     */
    private static final List<JsonNode> VALUES = Stream.of(
                    "\"x\"", "\"\"", "\" \"", "\"7\"", "\"1.5\"", "\"true\"", "7", "7.0", "1.5", "true", "{}", "[]")
            .map(JSON::readTree)
            .toList();

    /** No value of {@link #VALUES} is a date or an ID, so such a field reads none of them. */
    private static final Map<Class<?>, Form> SCALARS = Map.of(
            String.class, new Form("\"text\"", JsonNode::isString),
            LocalDate.class, new Form("\"2035-05-07\"", value -> false),
            UUID.class, new Form("\"0194d6f0-0000-7000-8000-00000000dead\"", value -> false),
            Integer.class, new Form("7", JsonNode::isIntegralNumber),
            Boolean.class, new Form("true", JsonNode::isBoolean),
            Double.class, new Form("1.5", JsonNode::isNumber),
            BigDecimal.class, new Form("1.5", JsonNode::isNumber));

    private static JsonMapper served;

    /** Builds the served mapper from the settings {@code application.properties} really holds. */
    @BeforeAll
    static void readTheCoresOwnSettings() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .run(context -> served = ServedJson.toStrictBuilder(context.getBean(JsonMapper.class))
                        .build());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bodyTypes")
    void GivenABodyWithEachFieldInItsOwnForm_WhenRead_ThenNoFieldIsLost(Class<?> bodyType) {
        String body = exampleOf(bodyType).toString();

        Object read = served.readValue(body, bodyType);

        assertThat(served.writeValueAsString(read)).isEqualTo(body);
    }

    @ParameterizedTest(name = "{0} at {1}: {2}")
    @MethodSource("bodiesWithOneValueOfAnotherType")
    void GivenAFieldOfAnotherJsonType_WhenTheBodyIsRead_ThenItIsRefusedAtThatField(
            Class<?> bodyType, String pointer, String body) {
        DatabindException refusal =
                catchThrowableOfType(DatabindException.class, () -> served.readValue(body, bodyType));

        assertThat(refusal).as("the refusal of %s", body).isNotNull();
        assertThat(ContractBreaks.toUnreadableBodyItems(new HttpMessageNotReadableException(
                        "unreadable", refusal, new MockHttpInputMessage(new byte[0]))))
                .containsExactly(ProblemItem.atPointer(WebCodes.WRONG_TYPE, pointer));
    }

    private static Stream<Class<?>> bodyTypes() {
        return GeneratedOperations.typesTakenFrom(RequestBody.class);
    }

    private static Stream<Arguments> bodiesWithOneValueOfAnotherType() {
        return bodyTypes()
                .flatMap(bodyType -> placesIn(bodyType, JsonPointer.empty())
                        .flatMap(place -> VALUES.stream()
                                .filter(value -> !place.form().alsoReads().test(value))
                                .map(value -> arguments(
                                        bodyType,
                                        place.pointer().toString(),
                                        withValueAt(exampleOf(bodyType), place.pointer(), value)
                                                .toString()))));
    }

    /** A type's own place, then its fields' at any depth. */
    private static Stream<Place> placesIn(Class<?> type, JsonPointer pointer) {
        Stream<Place> own = Stream.of(new Place(pointer, formOf(type)));
        return type.isRecord()
                ? Stream.concat(
                        own,
                        Stream.of(type.getRecordComponents())
                                .flatMap(field -> placesIn(field.getType(), pointer.appendProperty(nameOf(field)))))
                : own;
    }

    private static Form formOf(Class<?> type) {
        if (type.isRecord()) {
            return new Form(exampleOf(type).toString(), JsonNode::isObject);
        }
        if (Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || type.isArray()) {
            throw new AssertionError("a " + type.getName() + " needs its elements swept too, not a line in SCALARS");
        }
        Form form = SCALARS.get(type);
        if (form == null) {
            throw new AssertionError("add the contract's form of " + type.getName() + " to SCALARS");
        }
        return form;
    }

    private static ObjectNode exampleOf(Class<?> objectType) {
        ObjectNode example = JSON.createObjectNode();
        for (RecordComponent field : objectType.getRecordComponents()) {
            example.set(nameOf(field), JSON.readTree(formOf(field.getType()).example()));
        }
        return example;
    }

    private static JsonNode withValueAt(ObjectNode body, JsonPointer pointer, JsonNode value) {
        if (pointer.matches()) {
            return value;
        }
        ((ObjectNode) body.at(pointer.head())).set(pointer.last().getMatchingProperty(), value);
        return body;
    }

    private static String nameOf(RecordComponent field) {
        return field.getAccessor().getAnnotation(JsonProperty.class).value();
    }

    /**
     * How the contract writes a type.
     *
     * @param example a value in that form, as JSON
     * @param alsoReads whether a field of the type rightly reads one of {@link #VALUES} too
     */
    private record Form(String example, Predicate<JsonNode> alsoReads) {}

    /** A field, or the whole body, by its pointer. */
    private record Place(JsonPointer pointer, Form form) {}
}
