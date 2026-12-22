import { useRef, type ReactNode } from 'react'
import { BaseMap } from '../../../components/map/BaseMap.tsx'
import type { DeliveryDate } from '../../../lib/deliveryDate.ts'
import { useSolvedPlan } from '../solvedPlan.ts'
import { KeepPlanInView } from './KeepPlanInView.tsx'
import { MapLegend } from './MapLegend.tsx'
import type { PlanFit } from './planFit.ts'
import classes from './PlanMap.module.css'
import { PlanSigns } from './PlanSigns.tsx'

/** The plan the map is about, and the routes to draw on it. */
export interface PlanMapProps {
  readonly date: DeliveryDate
  /**
   * The layers that draw the routes and their stops, inside the map. MapLibre puts the layer it was
   * given last on top, whatever the order here, so one that must stay under the dropped orders' signs
   * names `DROPPED_ORDERS_RING` (DroppedOrderSigns.tsx) as its `beforeId` while the map has it.
   */
  readonly routeLines?: ReactNode
}

/**
 * The planning screen's map (FR-24, FR-149): the depots a solved plan's vehicles use, the orders it
 * drops, and a legend, over the base map. It draws no route itself: `routeLines` is the slot for the
 * layers that do. While the plan holds no result it is the base map alone.
 *
 * It stays on the page through every change of plan and date, since a new map loads its tiles again.
 */
export function PlanMap({ date, routeLines }: PlanMapProps) {
  const solved = useSolvedPlan(date)
  const lastFitRef = useRef<PlanFit>(undefined)

  return (
    <div className={classes.map}>
      <BaseMap>
        <KeepPlanInView lastFitRef={lastFitRef} />
        {routeLines}
        {solved !== undefined && (
          // A new one for each version of the plan, so the map waits for the orders of that version
          // before it is fitted to them.
          <PlanSigns
            key={solved.etag}
            plan={solved.plan}
            planVersion={solved.etag}
            date={date}
            lastFitRef={lastFitRef}
          />
        )}
      </BaseMap>
      {solved !== undefined && <MapLegend plan={solved.plan} date={date} />}
    </div>
  )
}
