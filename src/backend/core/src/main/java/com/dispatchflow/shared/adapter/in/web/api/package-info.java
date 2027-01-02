/**
 * The Spring MVC interfaces generated from {@code client-api} at every build into {@code
 * target/generated-sources}, one {@code <Tag>Api} for each module's resource (ADR-140 decision 2,
 * ADR-160). The generator writes nothing else into this package. This hand-written file marks it
 * {@code @NullMarked}, as the generator's {@code useJspecify} expects, and publishes it as the
 * kernel's named interface {@code adapter.in.web.api}, which the kernel's {@code adapter.in.web}
 * interface doesn't cover, since a named interface covers no subpackage (ADR-166 decision 6). Only
 * {@code web} and the modules' {@code in/web} adapters may use it ({@code ApplicationRules} rule
 * 22).
 */
@NullMarked
@NamedInterface("adapter.in.web.api")
package com.dispatchflow.shared.adapter.in.web.api;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
