package com.dispatchflow.archfixture.zeta.upper.application.service;

import org.springframework.modulith.NamedInterface;

/**
 * Rule 1: a module annotation is allowed on an application {@code package-info} only, never on a
 * class.
 */
@NamedInterface
public final class AnnotatedAsANamedInterface {}
