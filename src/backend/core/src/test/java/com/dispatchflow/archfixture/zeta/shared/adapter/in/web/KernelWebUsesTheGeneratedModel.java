package com.dispatchflow.archfixture.zeta.shared.adapter.in.web;

import com.dispatchflow.archfixture.zeta.shared.clientapi.model.ThingDto;

/**
 * Rule 22: the kernel's own adapter.in.web takes a generated model, though outside the generated
 * packages only web and a module's adapter.in.web may.
 */
public record KernelWebUsesTheGeneratedModel(ThingDto thing) {}
