/**
 * The {@code …Dto} records generated from {@code client-api} at every build into {@code
 * target/generated-sources} (ADR-140 decision 2, ADR-160). The generator writes nothing else into
 * this package. This hand-written file marks it {@code @NullMarked}, as the generator's {@code
 * useJspecify} expects, and publishes it as the kernel's named interface {@code
 * adapter.in.web.model}, which the kernel's {@code adapter.in.web} interface doesn't cover, since a
 * named interface covers no subpackage (ADR-166 decision 6). Only {@code web} and the modules'
 * {@code in/web} adapters may use it ({@code ApplicationRules} rule 22).
 */
@NullMarked
@NamedInterface("adapter.in.web.model")
package com.dispatchflow.shared.adapter.in.web.model;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
