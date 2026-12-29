import { useEffect, useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { ProblemMessage } from '../../../../components/ProblemMessage.tsx'
import type { DeliveryDate } from '../../../../lib/deliveryDate.ts'
import { RequestError } from '../../../../lib/problems.ts'
import { problemText } from '../../../../lib/problemText.ts'
import type { PlanWorkspace } from '../../planQueries.ts'
import { selectionIn, usePlanSelection } from '../../selectionStore.ts'
import { useSolvedPlan } from '../../solvedPlan.ts'
import { useOrdersOnDate, type DateOrder } from '../../useOrdersOnDate.ts'
import { DROPPED_ORDERS_RING } from '../DroppedOrderSigns.tsx'
import { publishDrawnRoutes } from './drawnRoutes.ts'
import classes from './PlanRouteLines.module.css'
import type { RouteLine, RouteStop } from './routeLinesSource.ts'
import { RouteLines } from './RouteLines.tsx'
import {
  isRoadNetworkUnavailable,
  ROAD_NETWORK_UNAVAILABLE,
  useRouteShapes,
} from './useRouteShapes.ts'

/** The date whose plan's routes to draw. */
export interface PlanRouteLinesProps {
  readonly date: DeliveryDate
}

/**
 * The date's plan's routes along the roads, and their stops, on the planning map (FR-24, FR-148):
 * the planning screen's `routeLines`. While the plan holds no result it draws nothing and asks for
 * nothing.
 *
 * It is the one place that joins a plan's stops with the date's orders, which give each stop its
 * place: the plan names its stops' orders by ID alone. A shape that can't be read says so over the
 * map, with a Try again of its own. The orders it says nothing of: the screen's one message for the
 * reads beside the plan already does, and its Try again reads them again, which brings the stops.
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
  const { t } = useTranslation('planning')
  const { t: tProblems } = useTranslation('problems')
  const { shapes, error: shapeError, retryFailed } = useRouteShapes(plan.routes, planVersion)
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
  const stops = useMemo(() => stopsOf(plan, orders.data), [plan, orders.data])

  useEffect(() => publishDrawnRoutes(lines), [lines])

  return (
    <>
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
      {shapeError instanceof RequestError && (
        <div className={classes.messages}>
          <ProblemMessage
            operation="read"
            failure={shapeError.failure}
            headline={t('map.routesNotDrawn')}
            {...(isRoadNetworkUnavailable(shapeError)
              ? { words: problemText(tProblems, ROAD_NETWORK_UNAVAILABLE) }
              : {})}
            onRetry={retryFailed}
          />
        </div>
      )}
    </>
  )
}

/**
 * Each stop of the plan with its order's place, numbered from 1 along its route as the stop table
 * numbers it. A stop whose order has no place, or whose order the date's list doesn't hold, is left
 * off the map (BR-14); its row in the stop table stays.
 */
function stopsOf(plan: PlanWorkspace, orders: readonly DateOrder[] | undefined): RouteStop[] {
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
