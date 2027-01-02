import type { components } from '@dispatchflow/api-client'
import { useQueries } from '@tanstack/react-query'
import { requireAnswer, requireBody, isBug, type ReadOptions } from '../../../../lib/coreCalls.ts'
import { coreClient } from '../../../../lib/coreClient.ts'
import { RequestError } from '../../../../lib/problems.ts'
import { ROUTE_SHAPES_KEY } from '../../../../lib/routeShapesKey.ts'
import type { Route } from '../../planQueries.ts'

/** One route's line along the roads, as `getRouteShape` answers it. */
export type RouteShape = components['schemas']['RouteShape']

/** What the map draws of a plan's shapes, and what the panel says of those that couldn't be read. */
export interface RouteShapes {
  /** The shapes to draw, in the plan's order: those read so far, but for one whose last read failed. */
  readonly shapes: readonly RouteShape[]
  /** The index of each route whose shape couldn't be read, in the plan's order. */
  readonly failedIndexes: readonly number[]
  /** Whether no route has a line to draw, and none is on its way. */
  readonly isNoneDrawn: boolean
  /** Why the first shape that failed did, or `null` while none has. */
  readonly error: Error | null
  /** Reads again each shape that failed. */
  readonly retryFailedReads: () => void
}

/** The code `getRouteShape` answers, with 503, while the core can't reach OSRM. */
export const ROAD_NETWORK_UNAVAILABLE = 'ROAD_NETWORK_UNAVAILABLE'

/**
 * Whether a shape's read failed because the core couldn't reach the road network. It goes by the
 * code alone: a 503 that carries a problem counts as busy only under `TRY_AGAIN_LATER`, so this
 * one reads as unexpected.
 */
export function isRoadNetworkUnavailable(error: Error | null): boolean {
  return (
    error instanceof RequestError &&
    error.failure.kind !== 'network' &&
    error.failure.problem?.code === ROAD_NETWORK_UNAVAILABLE
  )
}

/** Whether TanStack Query may read a shape again as the user returns to the tab, or is online again. */
const canRefetchByItself = ({ state }: { readonly state: { readonly error: Error | null } }) =>
  !isRoadNetworkUnavailable(state.error)

/**
 * Reads the line of each route along the roads (FR-24), one query per route, keyed by the route and
 * the version of the plan it was read with: a new version starts with no line, never the last one's
 * beside its own stops, and an unchanged plan is read from the cache. What changes a line without a
 * new version is a placed location, or a saved depot or vehicle, and each marks every shape stale
 * (`ROUTE_SHAPES_KEY`). While a line is read again it stays drawn; when that read fails it goes, since
 * what it runs through may have changed.
 *
 * A route nobody drives answers an empty line, which is no failure. While the page is open, a road
 * network that can't be reached is asked again only by the user's Try again: a stop no road reaches
 * answers so every time. Opening the page again asks again, since the stop may have been moved.
 *
 * The lines pass through customers' places, so they stay in TanStack Query's memory only (NFR-230),
 * which, once sign-in is built, the end of a session clears (NFR-269).
 *
 * @param routes the plan's routes, in the plan's order
 * @param planVersion the `ETag` the plan was read with
 * @param options `enabled: false` sends nothing, and gives what another part of the screen reads
 * @returns the lines to draw, each kept as the same object until a read changes it, and what there is
 *     to say of those that couldn't be read
 */
export function useRouteShapes(
  routes: readonly Route[],
  planVersion: string,
  { enabled = true }: ReadOptions = {},
): RouteShapes {
  return useQueries({
    queries: routes.map(({ routeId }) => ({
      queryKey: [...ROUTE_SHAPES_KEY, routeId, planVersion],
      queryFn: async ({ signal }: { signal: AbortSignal }): Promise<RouteShape> =>
        requireBody(
          requireAnswer(
            await coreClient.GET('/routes/{routeId}/shape', {
              params: { path: { routeId } },
              signal,
            }),
          ),
        ),
      staleTime: Infinity,
      refetchOnWindowFocus: canRefetchByItself,
      refetchOnReconnect: canRefetchByItself,
      enabled,
      throwOnError: isBug,
    })),
    combine: (results): RouteShapes => {
      const failed = results.filter(({ error }) => error !== null)
      return {
        // A shape read before keeps its data when a later read of it fails.
        shapes: results.flatMap(({ data, error }) =>
          data === undefined || error !== null ? [] : [data],
        ),
        failedIndexes: routes.flatMap(({ index }, at) => (results[at]?.error ? [index] : [])),
        isNoneDrawn: results.every(({ data, error }) => error !== null || data?.line.length === 0),
        error: failed[0]?.error ?? null,
        retryFailedReads: () => {
          for (const { refetch } of failed) {
            void refetch()
          }
        },
      }
    },
  })
}
