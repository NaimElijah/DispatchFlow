/**
 * The authentication helpers openapi-generator's RestClient library writes for the optimizer client
 * at every build. The optimization API takes no credential, so only the generated {@code ApiClient}
 * refers to them, and they publish no interface. This hand-written file marks the package {@code
 * @NullMarked}, as every adapter package is, and as the generator's {@code useJspecify} expects.
 */
@NullMarked
package com.dispatchflow.shared.adapter.out.optimizer.auth;

import org.jspecify.annotations.NullMarked;
