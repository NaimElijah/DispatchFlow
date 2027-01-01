/**
 * What a result was computed from, its <em>basis</em> (DL §17): {@link
 * com.dispatchflow.planning.domain.basis.SolveBasis}, the solve a plan is waiting for or was
 * computed from, and {@link com.dispatchflow.planning.domain.basis.ProposalBasis}, the plan
 * revision and time a proposal started from. The package also holds what accepting a proposal
 * judges: what was recorded since its basis, and whether each vehicle can still drive with the
 * driver the proposal gives it (BR-20, BR-25, BR-64).
 */
@NullMarked
package com.dispatchflow.planning.domain.basis;

import org.jspecify.annotations.NullMarked;
