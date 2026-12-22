package com.dispatchflow.web;

import com.dispatchflow.shared.adapter.in.web.ClientApi;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.lang.annotation.Annotation;
import java.lang.reflect.Parameter;
import java.util.Comparator;
import java.util.stream.Stream;

/**
 * What the operations generated from the contract take, so that a test over it covers a new operation
 * as soon as the contract declares it.
 */
final class GeneratedOperations {

    private GeneratedOperations() {}

    /** Every parameter of every operation. */
    static Stream<Parameter> parameters() {
        return new ClassFileImporter()
                .importPackages(ClientApi.GENERATED_API_PACKAGE).stream()
                        .flatMap(api -> Stream.of(api.reflect().getMethods()))
                        .flatMap(operation -> Stream.of(operation.getParameters()));
    }

    /**
     * The types of the operations' parameters that carry an annotation.
     *
     * @param place the annotation, such as {@code RequestBody}, which says where the value comes from
     * @return each type once, ordered by name
     */
    static Stream<Class<?>> typesTakenFrom(Class<? extends Annotation> place) {
        return parameters()
                .filter(parameter -> parameter.isAnnotationPresent(place))
                .<Class<?>>map(Parameter::getType)
                .distinct()
                .sorted(Comparator.comparing(Class::getName));
    }
}
