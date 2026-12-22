import { useEffect, type RefObject } from 'react'
import { useMap } from 'react-map-gl/maplibre'
import { boxAround, type GeoPoint } from './mapPoints.ts'

/** The room left between the plan's outermost points and the map's edges, in pixels. */
const PADDING = 56

/** No closer than this, so a plan of one stop still shows the streets around it. */
const CLOSEST_ZOOM = 15

/** What the map is to show, and what it last did. */
export interface FitToPlanProps {
  readonly points: readonly GeoPoint[]
  /** The version of the plan the points belong to. */
  readonly planVersion: string
  /** The version the map was last fitted to, kept outside the map, which a language change replaces. */
  readonly fittedVersionRef: RefObject<string | undefined>
}

/**
 * Moves the map to show a plan, once for each version of it: a dispatcher who then moves the map finds
 * it where they left it, whatever is read again. It draws nothing, and goes inside `BaseMap`.
 */
export function FitToPlan({ points, planVersion, fittedVersionRef }: FitToPlanProps) {
  const { current: map } = useMap()

  useEffect(() => {
    const box = boxAround(points)
    if (map === undefined || box === undefined || fittedVersionRef.current === planVersion) {
      return
    }
    fittedVersionRef.current = planVersion
    const [[west, south], [east, north]] = box
    map.fitBounds([west, south, east, north], { padding: PADDING, maxZoom: CLOSEST_ZOOM })
  }, [map, points, planVersion, fittedVersionRef])

  return null
}
