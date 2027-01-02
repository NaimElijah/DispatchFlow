import { useEffect, type RefObject } from 'react'
import { useMap } from 'react-map-gl/maplibre'
import { showOnMap, type PlanFit } from './planFit.ts'

/**
 * Shows the whole plan again when the map's size changes, unless the user has moved the map: the stop
 * table opens under it and takes some of its height, and MapLibre keeps only the middle in place, so
 * the plan's outermost stops would leave the map. It draws nothing, and goes inside `BaseMap`.
 */
export function KeepPlanInView({
  lastFitRef,
}: {
  readonly lastFitRef: RefObject<PlanFit | undefined>
}) {
  const { current: map } = useMap()

  useEffect(() => {
    if (map === undefined) {
      return
    }
    // Only a move the user made, by hand, key or button, carries the event that caused it.
    const onMoveStart = ({ originalEvent }: { readonly originalEvent?: unknown }) => {
      if (originalEvent !== undefined && lastFitRef.current !== undefined) {
        lastFitRef.current = { ...lastFitRef.current, isMovedByUser: true }
      }
    }
    const onResize = () => {
      const last = lastFitRef.current
      if (last !== undefined && !last.isMovedByUser) {
        showOnMap(map, last.corners, { animate: false })
      }
    }
    map.on('movestart', onMoveStart)
    map.on('resize', onResize)
    return () => {
      map.off('movestart', onMoveStart)
      map.off('resize', onResize)
    }
  }, [map, lastFitRef])

  return null
}
