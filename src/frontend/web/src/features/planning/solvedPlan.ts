import type { DeliveryDate } from '../../lib/deliveryDate.ts'
import { usePlan, usePlanOnDate, type PlanWorkspace, type VersionedPlan } from './planQueries.ts'

/**
 * Whether a plan holds a solve's result: routes to show, and something to say of what it leaves out.
 * One that is being solved again still holds its last routes, which are on their way out. One that was
 * abandoned may never have been solved, so only what it holds tells.
 */
export function holdsAResult({ status, routes, dropped, excluded }: PlanWorkspace): boolean {
  switch (status.kind) {
    case 'DRAFT':
    case 'SOLVING':
    case 'CANCELLED':
      return false
    case 'READY':
    case 'PUBLISHED':
    case 'COMPLETED':
      return true
    case 'ABANDONED':
      return routes.length > 0 || dropped.length > 0 || excluded.length > 0
  }
}

/**
 * The date's plan while it holds a solve's result, for a part of the screen that shows only that: the
 * map and the stop table. It sends nothing: the panel reads the plan. What lies on the map mounts once
 * MapLibre has loaded, and would otherwise read again a plan that was just read.
 *
 * @param date the delivery date
 */
export function useSolvedPlan(date: DeliveryDate): VersionedPlan | undefined {
  const { plan } = usePlanOnDate(date, { enabled: false })
  const { data } = usePlan(plan?.planId, undefined, { enabled: false })
  return data !== undefined && holdsAResult(data.plan) ? data : undefined
}
