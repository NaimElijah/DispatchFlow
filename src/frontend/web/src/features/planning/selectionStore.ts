import { create } from 'zustand'
import type { Route, Stop } from './planQueries.ts'

/** What the dispatcher chose: a route, or a stop, whose route is then the chosen one too. */
interface Selected {
  readonly routeId?: string
  readonly stopId?: string
}

/** The planning screen's one selection, and what changes it. */
export interface PlanSelection extends Selected {
  /** Chooses a route, and no stop of it. */
  readonly selectRoute: (routeId: string) => void
  /** Chooses a stop, wherever it was picked: in the route's table or on the map (FR-150). */
  readonly selectStop: (stopId: string) => void
  /** Chooses nothing, so every route shows alike. */
  readonly clear: () => void
}

/**
 * The one selection that the route cards, the stop table and the map share (FR-150, TS §10). It holds
 * IDs only, in memory only (NFR-230), and once sign-in is built the end of a session clears it
 * (NFR-269, `rootRoute.ts`). Read what it comes to in a plan through {@link selectionIn}, never by
 * its IDs, which can be another plan's.
 *
 * It outlives a plan on purpose. A re-solve keeps the IDs of the stops it keeps, so the choice stays
 * on them, and an ID that a plan doesn't hold selects nothing there.
 */
export const usePlanSelection = create<PlanSelection>()((set) => ({
  selectRoute: (routeId) => set({ routeId, stopId: undefined }),
  selectStop: (stopId) => set({ routeId: undefined, stopId }),
  clear: () => set({ routeId: undefined, stopId: undefined }),
}))

/** The chosen route of a plan, and the chosen stop on it, if one is. */
export interface SelectionInPlan {
  readonly route: Route | undefined
  readonly stopId: Stop['stopId'] | undefined
}

/**
 * What a selection comes to in a plan's routes. A stop is found wherever it is now, since it keeps
 * its ID when it moves to another route (DL §17).
 *
 * @param routes the plan's routes
 * @param selected the store's state
 */
export function selectionIn(
  routes: readonly Route[],
  { routeId, stopId }: Selected,
): SelectionInPlan {
  const route = routes.find((candidate) =>
    stopId === undefined
      ? candidate.routeId === routeId
      : candidate.stops.some((stop) => stop.stopId === stopId),
  )
  return { route, stopId: route && stopId }
}
