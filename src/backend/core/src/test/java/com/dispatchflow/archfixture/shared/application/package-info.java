/**
 * The fixtures' kernel application package, which carries Spring Modulith's named-interface
 * annotation as the kernel's own application package does (ADR-120 decision 2, ADR-166).
 */
@NullMarked
@NamedInterface
package com.dispatchflow.archfixture.shared.application;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
