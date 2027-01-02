/**
 * The optimization API's operations, generated from {@code optimization-api} v1 at every build into
 * {@code target/generated-sources} with openapi-generator's RestClient library: {@code SolveApi} and
 * the health check's (ADR-043, ADR-130 decision 5). The generator writes nothing else into this
 * package. This hand-written file marks it {@code @NullMarked}, as the generator's {@code useJspecify}
 * expects, and publishes it as the kernel's named interface {@code adapter.out.optimizer.api}, which
 * the kernel's {@code adapter.out.optimizer} interface doesn't cover, since a named interface covers
 * no subpackage (ADR-166 decision 6). Only Planning's and Reporting's {@code optimizer} adapters
 * may use it ({@code ApplicationRules} rule 12).
 */
@NullMarked
@NamedInterface("adapter.out.optimizer.api")
package com.dispatchflow.shared.adapter.out.optimizer.api;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
