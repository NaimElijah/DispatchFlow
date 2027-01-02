import { useEffect, useMemo } from 'react'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import type { PlanWorkspace } from '../../planQueries.ts'
import { selectionIn, usePlanSelection } from '../../selectionStore.ts'
import { useSolvedPlan } from '../../solvedPlan.ts'
import { useOrdersOnDate, type DateOrder } from '../../useOrdersOnDate.ts'
import { DROPPED_ORDERS_RING } from '../DroppedOrderSigns.tsx'
import { exposeDrawnRoutesOnWindow } from './drawnRoutes.ts'
import type { RouteLine, RouteStop } from './toRouteLinesGeoJson.ts'
import { RouteLines } from './RouteLines.tsx'
import { useRouteShapes } from './useRouteShapes.ts'

/** The date whose plan's routes to draw. */
export interface PlanRouteLinesProps {
  readonly date: DeliveryDate
}

/**
 * The date's plan's routes along the roads, and their stops, on the planning map (FR-24, FR-148):
 * the planning screen's `routeLines`. While the plan holds no result it draws nothing and asks for
 * nothing.
 *
 * It joins each of the plan's stops with its order, which gives the stop its place: the plan names
 * its stops' orders by ID alone. It shows no message: the panel beside the map reads the shapes,
 * and says which of them, or that the orders, couldn't be read (`PlanResult`).
 */
export function PlanRouteLines({ date }: PlanRouteLinesProps) {
  const solved = useSolvedPlan(date)
  return solved === undefined ? null : (
    <DrawnPlan plan={solved.plan} planVersion={solved.etag} date={date} />
  )
}

interface DrawnPlanProps {
  readonly plan: PlanWorkspace
  readonly planVersion: string
  readonly date: DeliveryDate
}

function DrawnPlan({ plan, planVersion, date }: DrawnPlanProps) {
  // The panel reads the shapes. A read from here would ask again for one that failed with each new
  // map, which a change of language draws.
  const { shapes } = useRouteShapes(plan.routes, planVersion, { enabled: false })
  // Orders are personal data: a plan with no stop has no place to look up.
  const orders = useOrdersOnDate(date, {
    enabled: plan.routes.some(({ stops }) => stops.length > 0),
  })
  const selection = usePlanSelection()
  const { route: chosenRoute, stopId } = selectionIn(plan.routes, selection)

  const lines = useMemo(
    () =>
      shapes.flatMap((shape): RouteLine[] =>
        // A route nobody drives, or with fewer than two places known, has no line to draw.
        shape.line.length === 0 ? [] : [{ ...shape, label: String(shape.index) }],
      ),
    [shapes],
  )
  const stops = useMemo(() => buildRouteStops(plan, orders.data), [plan, orders.data])

  useEffect(() => exposeDrawnRoutesOnWindow(lines), [lines])

  return (
    <RouteLines
      routes={lines}
      stops={stops}
      date={date}
      selectedRoute={chosenRoute?.routeId}
      selectedStopId={stopId}
      onStopClick={selection.selectStop}
      onPopupClose={() => {
        if (chosenRoute !== undefined) {
          selection.selectRoute(chosenRoute.routeId)
        }
      }}
      beneath={DROPPED_ORDERS_RING}
    />
  )
}

/**
 * Each stop of the plan with its order's place, numbered from 1 along its route as the stop table
 * numbers it. A stop whose order has no place, or whose order the date's list doesn't hold, is left
 * off the map; its row in the stop table stays.
 */
function buildRouteStops(
  plan: PlanWorkspace,
  orders: readonly DateOrder[] | undefined,
): RouteStop[] {
  if (orders === undefined) {
    return []
  }
  const places = new Map(orders.map(({ orderId, location }) => [orderId, location]))
  return plan.routes.flatMap(({ routeId, index, stops }) =>
    stops.flatMap(({ stopId, orderId, plannedArrival }, position): RouteStop[] => {
      const location = places.get(orderId)
      return location === undefined
        ? []
        : [
            {
              stopId,
              routeId,
              index,
              sequence: position + 1,
              location,
              ...(plannedArrival === undefined ? {} : { plannedArrival }),
            },
          ]
    }),
  )
}
