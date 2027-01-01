package com.dispatchflow.planning.application.port.out.proposal;

import com.dispatchflow.planning.domain.plan.ReoptimizationProposal;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.application.StaleVersion;
import java.util.Optional;

/**
 * Where re-optimization proposals are kept: written once by the job that computed them, and changed
 * only to be declined (DL §3.6, §4.4, FR-36, BR-26). The persistence adapter loads one whole, which
 * its {@code @PostLoad} check checks (ADR-126).
 */
public interface ProposalRepository {

    /**
     * Finds a proposal by its ID.
     *
     * @param id the proposal
     * @return the proposal, or empty when no proposal has the ID
     * @throws com.dispatchflow.shared.StoredStateInvalid when the stored proposal breaks its load
     *     check
     */
    Optional<ReoptimizationProposal> find(ProposalId id);

    /**
     * Adds the proposal a succeeded re-optimization created, in the job's transaction (DL §6.1).
     *
     * <p>It writes at once everything the caller's transaction holds unwritten. So the job, whose
     * command created the proposal, is saved before this is called: written here, the job's change
     * would not move its version when the job is saved, and that save would fail.
     *
     * @param proposal the proposal, never saved
     * @throws StaleVersion when another call stored a proposal with its ID first
     */
    void add(ReoptimizationProposal proposal);

    /**
     * Saves a declined proposal with its version check, in the caller's transaction (BR-76).
     *
     * @param proposal the proposal, at the version it was loaded at
     * @throws StaleVersion when the proposal changed since it was loaded
     */
    void save(ReoptimizationProposal proposal);
}
