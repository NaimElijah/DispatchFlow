/**
 * The optimization API's request, answer and error models, generated from {@code optimization-api}
 * v1 at every build into {@code target/generated-sources}, each {@code oneOf} an interface whose
 * {@code kind} picks the class (ADR-043, ADR-130 decision 5). The generator writes nothing else into
 * this package. This hand-written file marks it {@code @NullMarked}, as the generator's {@code
 * useJspecify} expects, and publishes it as the kernel's named interface {@code
 * adapter.out.optimizer.model} (ADR-166 decision 6). Only Planning's and Reporting's {@code optimizer}
 * adapters may use it ({@code ApplicationRules} rule 12), and no type of it leaves them.
 */
@NullMarked
@NamedInterface("adapter.out.optimizer.model")
package com.dispatchflow.shared.adapter.out.optimizer.model;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
