package com.dispatchflow.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.type.LogicalType;

/**
 * Makes the JSON converter of the API the core serves strict (ADR-140 decision 9): a request
 * body's property its schema doesn't declare, at any depth, and a key given twice in one object
 * both answer 400. Only the served converter is: the shared {@code JsonMapper} bean keeps
 * tolerating unknown properties, and so does the optimizer client, which has a mapper of its own
 * ({@code OptimizerJson}), because an optional field added to a response isn't a breaking change.
 *
 * <p>It reads each value only in the contract's form, and answers 400 at the field to any other
 * (ADR-212). Jackson's own readers turn a number into a text, a date-time into a date by keeping
 * its first ten characters, a Base64 text into an ID, and a blank text into no number. {@code
 * application.properties} refuses the other lenient forms of a number and a boolean, for the shared
 * mapper and so for this converter's copy of it.
 *
 * <p>The same converter leaves an optional field with no value out of every answer, as the client
 * API's contract promises, rather than writing {@code null} (ADR-160). The generated models mark
 * such a field {@code @Nullable}, so the rule sits here, once for every answer, and not on each
 * model.
 *
 * <p>It also writes every {@code date-time}, the generated models' {@code OffsetDateTime}, in the one
 * form the contract promises: UTC with {@code Z}, and no fraction of a second or exactly three digits
 * of one (ADR-155). Jackson's own writer gives as many digits as the value has, so half a second would
 * go out as {@code .5}, which JavaScript's date format doesn't read.
 */
@Configuration(proxyBeanMethods = false)
class ServedJson {

    /**
     * Replaces the server's JSON converter with a strict one built from the shared mapper, so every
     * setting {@code application.properties} gives the mapper still holds. It runs after Spring
     * Boot's own customizer, at order 0, which set the tolerant one.
     *
     * @param shared the application's {@code JsonMapper}
     * @return the customizer
     */
    @Bean
    @Order(1)
    ServerHttpMessageConvertersCustomizer servedJsonIsStrict(JsonMapper shared) {
        return builder -> builder.withJsonConverter(new JacksonJsonHttpMessageConverter(toStrictBuilder(shared)));
    }

    /**
     * A strict copy of a mapper. It is a builder, not a mapper, because the converter's builder
     * constructor adds the mix-in that writes a {@code ProblemDetail}'s properties at the top
     * level, and its mapper constructor doesn't.
     *
     * @param shared the mapper to copy, left unchanged
     * @return a builder of the copy, refusing unknown properties, duplicate keys and values in another
     *     form than the contract's, leaving absent values out of what it writes, and writing each
     *     instant in the contract's form
     */
    static JsonMapper.Builder toStrictBuilder(JsonMapper shared) {
        return shared.rebuild()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .changeDefaultPropertyInclusion(
                        inclusion -> inclusion.withValueInclusion(JsonInclude.Include.NON_ABSENT))
                // Blank text is no value to Jackson, so {"priority": " "} would read as no priority at all.
                .withCoercionConfigDefaults(anyType -> anyType.setAcceptBlankAsEmpty(false))
                .withCoercionConfig(
                        LogicalType.Textual,
                        text -> text.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                                .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                                .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
                .addModule(new SimpleModule("contract-forms")
                        .addDeserializer(
                                LocalDate.class,
                                new ContractTextDeserializer<>(LocalDate.class, ContractForms::parseDate))
                        .addDeserializer(UUID.class, new ContractTextDeserializer<>(UUID.class, ContractForms::parseId))
                        .addSerializer(OffsetDateTime.class, new ContractInstantSerializer()));
    }

    /**
     * Reads a value the contract writes as a JSON string, in one form only. Jackson's own readers
     * can't be made this strict: with every leniency off, its date reader still takes an array and
     * spaces around the text.
     *
     * <p>It refuses through Jackson's own exceptions, which carry the field's path, so {@link
     * ContractBreaks} names the field.
     */
    private static final class ContractTextDeserializer<T> extends ValueDeserializer<T> {

        private final Class<T> type;
        private final Function<String, T> form;

        /**
         * @param type the type it reads
         * @param form reads the string, and throws an {@code IllegalArgumentException} when it isn't in
         *     the contract's form
         */
        ContractTextDeserializer(Class<T> type, Function<String, T> form) {
            this.type = type;
            this.form = form;
        }

        @Override
        public T deserialize(JsonParser json, DeserializationContext context) {
            if (!json.hasToken(JsonToken.VALUE_STRING)) {
                throw context.wrongTokenException(json, type, JsonToken.VALUE_STRING, "the contract writes a string");
            }
            String text = json.getString();
            try {
                return form.apply(text);
            } catch (IllegalArgumentException notInForm) {
                throw context.weirdStringException(text, type, "not in the contract's form");
            }
        }
    }

    /** Writes an instant in UTC, cut to the millisecond (ADR-155 decision 1). */
    private static final class ContractInstantSerializer extends ValueSerializer<OffsetDateTime> {

        @Override
        public void serialize(OffsetDateTime value, JsonGenerator json, SerializationContext context) {
            // Instant's own text has no fraction, or digits in groups of three.
            json.writeString(value.toInstant().truncatedTo(ChronoUnit.MILLIS).toString());
        }
    }
}
