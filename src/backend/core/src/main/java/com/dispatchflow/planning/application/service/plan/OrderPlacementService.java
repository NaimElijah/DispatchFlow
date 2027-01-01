package com.dispatchflow.planning.application.service.plan;

import com.dispatchflow.orders.application.spi.OrderPlacement;
import com.dispatchflow.orders.application.spi.OrderPlacementFact;
import com.dispatchflow.orders.application.spi.PlacementFact;
import com.dispatchflow.planning.application.port.out.PlanningViews;
import com.dispatchflow.shared.Attempt;
import com.dispatchflow.shared.DeliveryDate;
import com.dispatchflow.shared.OrderId;
import java.util.List;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Planning's implementation of Customers &amp; Orders' {@link OrderPlacement} (DL §2.1's dashed arrow,
 * DL §9.6, BR-33): it reads where the plans of a date hold its orders through {@link PlanningViews}.
 * An abandoned or cancelled plan's orders count as unplanned (BR-131, FR-337), which the answer's
 * plan status tells.
 *
 * <p>{@link #getPlacement} reads only the plans of the date the caller names, so an order's old
 * date never answers for it after a reschedule.
 *
 * <p>To Be Implemented. {@link #getPlacement} still throws. Once built, it reads the same view as
 * {@link #listPlacementsOn} (ADR-121 decision 7). Until that view's read is built, {@code
 * listPlacementsOn} answers no entry (ADR-214).
 */
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class OrderPlacementService implements OrderPlacement {

    private final PlanningViews views;

    /**
     * Creates the service.
     *
     * @param views Planning's read side
     */
    public OrderPlacementService(PlanningViews views) {
        this.views = views;
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented.
     */
    @Override
    public PlacementFact getPlacement(OrderId order, DeliveryDate date, Attempt attempt) {
        throw new UnsupportedOperationException("To Be Implemented.");
    }

    /**
     * {@inheritDoc}
     *
     * <p>To Be Implemented. It answers no entry for now, which reads as "no plan holds any order",
     * so no operation sends an order's status until this and Live Operations' read of the date's
     * stop states are built (ADR-214). It waits for {@link PlanningViews#listPlacementsOn}, the
     * read of where the date's stored plans hold its orders.
     */
    @Override
    public List<OrderPlacementFact> listPlacementsOn(DeliveryDate date) {
        return List.of();
    }
}
