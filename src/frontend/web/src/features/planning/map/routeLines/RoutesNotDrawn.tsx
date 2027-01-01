import { useTranslation } from 'react-i18next'
import { problemText } from '../../../../lib/problemText.ts'
import type { Route } from '../../planQueries.ts'
import { ReadFailure } from '../../ReadFailure.tsx'
import {
  isRoadNetworkUnavailable,
  ROAD_NETWORK_UNAVAILABLE,
  useRouteShapes,
} from './useRouteShapes.ts'

/** The routes of a solved plan, and the version of the plan they were read with. */
export interface RoutesNotDrawnProps {
  readonly routes: readonly Route[]
  readonly planVersion: string
}

/**
 * Reads the routes' shapes for the map, and says which routes it doesn't draw because theirs couldn't be
 * read, why, and offers to try them again; nothing while none has failed. It goes in the panel beside
 * the map: over the map it would hide the legend, the stops under it and, in Hebrew, the zoom buttons.
 */
export function RoutesNotDrawn({ routes, planVersion }: RoutesNotDrawnProps) {
  const { t } = useTranslation('planning')
  const { t: tProblems } = useTranslation('problems')
  const { failedIndexes, isNoneDrawn, error, retryFailedReads } = useRouteShapes(
    routes,
    planVersion,
  )
  return (
    <ReadFailure
      error={error}
      headline={
        isNoneDrawn
          ? t('map.noRouteDrawn')
          : t('map.routesNotDrawn', {
              count: failedIndexes.length,
              routes: failedIndexes.join(', '),
            })
      }
      words={
        isRoadNetworkUnavailable(error)
          ? problemText(tProblems, ROAD_NETWORK_UNAVAILABLE)
          : undefined
      }
      onRetry={retryFailedReads}
    />
  )
}
