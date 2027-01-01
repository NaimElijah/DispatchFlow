import type { PlanWorkspace } from '../planQueries.ts'

/** The figures that sum a solved plan up. */
export interface PlanTotals {
  /** The orders this plan is about: those it plans and those it drops. The date may have others. */
  readonly orders: number
  readonly planned: number
  readonly dropped: number
  /** The vehicles that drive. */
  readonly vehicles: number
  /** How far they drive together, or `undefined` while the core doesn't say it of one of them. */
  readonly distanceMetres: number | undefined
  /** How long they drive together, without waiting or service, or `undefined` the same way. */
  readonly drivingSeconds: number | undefined
}

/** Adds figures up, or gives none when one is missing: a sum without it would look like a whole one. */
function sumIfAllKnown(figures: readonly (number | undefined)[]): number | undefined {
  let sum = 0
  for (const figure of figures) {
    if (figure === undefined) {
      return undefined
    }
    sum += figure
  }
  return sum
}

/**
 * Sums a solved plan up over the routes the screen shows (FR-232). A route with no stops isn't
 * driven, so it adds nothing, and its missing distance takes nothing away.
 */
export function planTotalsOf({
  routes,
  dropped,
}: Pick<PlanWorkspace, 'routes' | 'dropped'>): PlanTotals {
  const driven = routes.filter(({ stops }) => stops.length > 0)
  const planned = driven.reduce((count, { stops }) => count + stops.length, 0)
  return {
    orders: planned + dropped.length,
    planned,
    dropped: dropped.length,
    vehicles: new Set(driven.map(({ vehicleId }) => vehicleId)).size,
    distanceMetres: sumIfAllKnown(driven.map((route) => route.distanceMetres)),
    drivingSeconds: sumIfAllKnown(driven.map((route) => route.drivingSeconds)),
  }
}
