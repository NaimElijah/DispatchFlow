import type { components } from '@dispatchflow/api-client'
import { useQueries } from '@tanstack/react-query'
import { answerOf, bodyOf, isBug, retryRead } from '../../../../lib/coreCalls.ts'
import { coreClient } from '../../../../lib/coreClient.ts'
import { RequestError } from '../../../../lib/problems.ts'
import { ROUTE_SHAPES_KEY } from '../../../../lib/routeShapesKey.ts'
import type { Route } from '../../planQueries.ts'

/** One route's line along the roads, as `getRouteShape` answers it. */
export type RouteShape = components['schemas']['RouteShape']

/** What the map draws of a plan's shapes, and what it says of those it couldn't read. */
export interface RouteShapes {
  /** The shapes read so far, in the plan's order. */
  readonly shapes: readonly RouteShape[]
  /** Why the first shape that failed did, or `null` while none has. */
  readonly error: Error | null
  /** Reads again each shape that failed. */
  readonly retryFailed: () => void
}

/** The code `getRouteShape` answers, with 503, while the core can't reach OSRM. */
export const ROAD_NETWORK_UNAVAILABLE = 'ROAD_NETWORK_UNAVAILABLE'

/**
 * Whether a shape's read failed because the core couldn't reach the road network. It goes by the code
 * alone: the app takes a 503 for busy only under `TRY_AGAIN_LATER`, so this one reads as unexpected.
 */
export function isRoadNetworkUnavailable(error: Error | null): boolean {
  return (
    error instanceof RequestError &&
    error.failure.kind !== 'network' &&
    error.failure.problem?.code === ROAD_NETWORK_UNAVAILABLE
  )
}

/**
 * Reads the line of each route along the roads (FR-24), one query per route, keyed by the route and
 * the version of the plan it was read with: a new solve reads them again, and an unchanged plan from
 * the cache, since a line never changes on its own. A placed location is the one exception, which
 * marks every shape stale (`ROUTE_SHAPES_KEY`). While a read runs again, the last line stays drawn.
 *
 * A route nobody drives answers an empty line. A road network that can't be reached is never asked
 * again by itself: a stop no road reaches answers so every time, so only the user's Try again asks.
 * The lines pass through customers' places, so they stay in TanStack Query's memory only (NFR-269).
 *
 * @param routes the plan's routes, in the plan's order
 * @param planVersion the `ETag` the plan was read with
 * @returns the lines read so far, in the plan's order, each kept as the same object until a read
 *     changes it; the first failed read's error, if any; and what asks again for each that failed
 */
export function useRouteShapes(routes: readonly Route[], planVersion: string): RouteShapes {
  return useQueries({
    queries: routes.map(({ routeId }) => ({
      queryKey: [...ROUTE_SHAPES_KEY, routeId, planVersion],
      queryFn: async ({ signal }: { signal: AbortSignal }): Promise<RouteShape> =>
        bodyOf(
          answerOf(
            await coreClient.GET('/routes/{routeId}/shape', {
              params: { path: { routeId } },
              signal,
            }),
          ),
        ),
      staleTime: Infinity,
      placeholderData: (last: RouteShape | undefined) => last,
      retry: (failureCount: number, error: Error) =>
        !isRoadNetworkUnavailable(error) && retryRead(failureCount, error),
      throwOnError: isBug,
    })),
    combine: (results): RouteShapes => {
      const failed = results.filter(({ error }) => error !== null)
      return {
        shapes: results.flatMap(({ data }) => (data === undefined ? [] : [data])),
        error: failed[0]?.error ?? null,
        retryFailed: () => {
          for (const { refetch } of failed) {
            void refetch()
          }
        },
      }
    },
  })
}
