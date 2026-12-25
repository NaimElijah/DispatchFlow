import { useMemo, type RefObject } from 'react'
import { Marker } from 'react-map-gl/maplibre'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import type { PlanWorkspace } from '../planQueries.ts'
import { usePlanDetails } from '../usePlanDetails.ts'
import { DepotIcon } from './DepotIcon.tsx'
import { DroppedOrderSigns } from './DroppedOrderSigns.tsx'
import { FitToPlan } from './FitToPlan.tsx'
import { depotsOf, placesOf } from './mapPoints.ts'
import type { PlanFit } from './planFit.ts'
import classes from './PlanSigns.module.css'

/** The solved plan to show on the map, and what the map was last fitted to. */
export interface PlanSignsProps {
  readonly plan: PlanWorkspace
  readonly planVersion: string
  readonly date: DeliveryDate
  readonly lastFitRef: RefObject<PlanFit | undefined>
}

/**
 * A solved plan's depots and dropped orders on the map (FR-149), with the map moved to show the plan.
 * It goes inside `BaseMap`.
 */
export function PlanSigns({ plan, planVersion, date, lastFitRef }: PlanSignsProps) {
  const details = usePlanDetails(plan, date)
  const { orders, ordersAreRead, registerIsRead, placesAreComplete } = details
  const depots = depotsOf(plan, details)
  const droppedPlaces = useMemo(() => placesOf(plan.dropped, orders), [plan, orders])

  return (
    <>
      {ordersAreRead && registerIsRead && (
        <FitToPlan
          planId={plan.planId}
          planVersion={planVersion}
          // The stops and the depots, and no dropped order: one that no road reaches can be a
          // country away.
          points={[
            ...placesOf(
              plan.routes.flatMap(({ stops }) => stops),
              orders,
            ),
            ...depots.map(({ location }) => location),
          ]}
          isWhole={placesAreComplete}
          lastFitRef={lastFitRef}
        />
      )}
      <DroppedOrderSigns places={droppedPlaces} />
      {depots.map(({ depotId, name, location }) => (
        <Marker key={depotId} longitude={location.longitude} latitude={location.latitude}>
          <div className={classes.depot}>
            <DepotIcon />
            <bdi className={classes.depotName}>{name}</bdi>
          </div>
        </Marker>
      ))}
    </>
  )
}
