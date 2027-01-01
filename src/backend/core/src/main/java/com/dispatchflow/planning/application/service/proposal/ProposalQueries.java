package com.dispatchflow.planning.application.service.proposal;

import com.dispatchflow.access.application.api.Actor;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.planning.application.port.out.ProposalPreviewView;
import com.dispatchflow.shared.ProposalId;
import com.dispatchflow.shared.application.NotFound;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The re-optimization preview a dispatcher judges before accepting or declining it (FR-36, FR-103,
 * FR-334, BR-81). It is a dispatcher screen: the Driver role never sees a preview not yet accepted,
 * whatever the account's other roles (BR-41), which this class enforces once it is built.
 *
 * <p>To Be Implemented.
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ProposalQueries {

    private final PlanningViews views;

    /**
     * Creates the queries.
     *
     * @param views Planning's read side
     */
    public ProposalQueries(PlanningViews views) {
        this.views = views;
    }

    /**
     * A proposal's preview.
     *
     * <p>To Be Implemented.
     *
     * @param actor the dispatcher
     * @param proposal the proposal
     * @return what changes for each driver, the drops, the broken windows, the withdrawn vehicles, the
     *     vehicles without a usable position, the goods hand-overs, the change in the totals, the
     *     objective, whether the proposal is ready or declined, and the proposal's and the plan's
     *     versions that a decline and an accept send (BR-76)
     * @throws NotFound when no proposal has the ID
     */
    public ProposalPreviewView getPreview(Actor actor, ProposalId proposal) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }
}
