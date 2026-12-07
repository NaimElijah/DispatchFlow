/**
 * Rule 1: a kernel package other than the kernel's own and its application package may carry no
 * module annotation, so this named interface is flagged.
 */
@NullMarked
@NamedInterface
package com.dispatchflow.archfixture.shared.other;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.NamedInterface;
