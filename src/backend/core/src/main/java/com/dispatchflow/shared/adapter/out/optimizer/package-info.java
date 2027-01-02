/**
 * The optimizer client (ADR-043, ADR-130): the code generated from {@code optimization-api} v1, with
 * openapi-generator's RestClient library, beside the hand-written JSON mapper it is used with,
 * {@code OptimizerJson}. Planning's {@code optimizer} adapter wraps the client for its own ports,
 * and Reporting's does too once the baseline is built. The client implements no port, and its types
 * never leave those adapters.
 */
@NullMarked
@NamedInterface("adapter.out.optimizer")
package com.dispatchflow.shared.adapter.out.optimizer;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
