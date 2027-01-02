/**
 * Rule 1: a domain package-info may carry Spring Modulith's annotations, not another framework's,
 * so this {@code @Configured} is flagged.
 */
@Configured
package com.dispatchflow.archfixture.delta.domain;

import com.dispatchflow.archfixture.otherframework.Configured;
