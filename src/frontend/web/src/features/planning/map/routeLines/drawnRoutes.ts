import type { RouteLine } from './toRouteLinesGeoJson.ts'

/**
 * The name of the global under which a development or test build lists the routes the map draws.
 * The lines are on MapLibre's canvas, so the page holds no element to count: the demo's browser
 * script, once written (#259), reads this through `page.evaluate` instead.
 */
export const DRAWN_ROUTES_HOOK = 'dispatchflowDrawnRoutes'

/** One route the map draws, as the hook lists it: IDs and counts only, never a place (NFR-19). */
export interface DrawnRoute {
  readonly routeId: string
  readonly index: number
  /** How many points its line has. */
  readonly points: number
}

/**
 * Lists the drawn routes under {@link DRAWN_ROUTES_HOOK}, in a development or test build only: a
 * production build sets nothing, and Vite leaves the code out of it.
 *
 * @param routes the routes drawn now, each with its line
 * @returns what takes the list away again, once nothing draws them
 */
export function exposeDrawnRoutesOnWindow(routes: readonly RouteLine[]): () => void {
  if (!import.meta.env.DEV) {
    return () => {}
  }
  const hooks = window as unknown as Record<string, readonly DrawnRoute[] | undefined>
  hooks[DRAWN_ROUTES_HOOK] = routes.map(({ routeId, index, line }) => ({
    routeId,
    index,
    points: line.length,
  }))
  return () => {
    hooks[DRAWN_ROUTES_HOOK] = undefined
  }
}
