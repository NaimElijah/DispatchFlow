import { useEffect, type RefObject } from 'react'
import { useMap } from 'react-map-gl/maplibre'
import { boxAround, type GeoPoint } from './mapPoints.ts'
import { showOnMap, type PlanFit } from './planFit.ts'

/** What the map is to show, and what it last did. */
export interface FitToPlanProps {
  readonly planId: string
  /** The version of the plan the points belong to. */
  readonly planVersion: string
  readonly points: readonly GeoPoint[]
  /** Whether no point is missing because its read failed, or is being tried again. */
  readonly isWhole: boolean
  /** What the map was last fitted to, kept outside the map, which a language change replaces. */
  readonly lastFitRef: RefObject<PlanFit | undefined>
}

/**
 * Moves the map to show a plan when it loads, and again when a new version of it has its stops
 * and depots within another box. In between, a dispatcher who moves the map finds it where they
 * left it, whatever is read again: a customer's corrected location doesn't move it. When a read
 * failed, the map shows what is known, and moves once more when the rest is. It draws nothing,
 * and goes inside `BaseMap`.
 */
export function FitToPlan({ planId, planVersion, points, isWhole, lastFitRef }: FitToPlanProps) {
  const { current: map } = useMap()

  useEffect(() => {
    const corners = boxAround(points)
    const last = lastFitRef.current
    const isDone = last?.planId === planId && last.planVersion === planVersion && last.isWhole
    if (map === undefined || corners === undefined || isDone) {
      return
    }
    const showsTheSame = last?.planId === planId && String(last.corners) === String(corners)
    lastFitRef.current = {
      planId,
      planVersion,
      isWhole,
      corners,
      isMovedByUser: showsTheSame && last.isMovedByUser,
    }
    if (!showsTheSame) {
      showOnMap(map, corners, { animate: true })
    }
  }, [map, planId, planVersion, points, isWhole, lastFitRef])

  return null
}
