/**
 * The basis of a result (DL §17): {@link com.dispatchflow.planning.domain.basis.SolveBasis}, the
 * solve that made a plan's routes, and {@link
 * com.dispatchflow.planning.domain.basis.ProposalBasis}, the revision and time a proposal started
 * from, with what was recorded since a proposal's basis and whether each vehicle is still as solved
 * (BR-20), which accepting the proposal judges (BR-25, BR-64).
 */
@NullMarked
package com.dispatchflow.planning.domain.basis;

import org.jspecify.annotations.NullMarked;
