import type { MapRef } from 'react-map-gl/maplibre'
import type { LongitudeLatitude } from './mapPoints.ts'

/** The room left between the plan's outermost points and the map's edges, in pixels. */
const PADDING = 56

/** No closer than this, so a plan of one stop still shows the streets around it. */
const CLOSEST_ZOOM = 15

/** The south-western and north-eastern corners of a part of the map. */
export type MapCorners = readonly [LongitudeLatitude, LongitudeLatitude]

/** What the map was last moved to show. */
export interface PlanFit {
  readonly planId: string
  readonly planVersion: string
  /** Whether the place of everything in that version was known, so there is nothing to wait for. */
  readonly isWhole: boolean
  readonly corners: MapCorners
  /** Whether the user has moved the map since, so it is theirs to leave where it is. */
  readonly isMovedByUser: boolean
}

/** Moves the map to show a part of it whole. */
export function showOnMap(map: MapRef, corners: MapCorners, { animate }: { animate: boolean }) {
  const [[west, south], [east, north]] = corners
  map.fitBounds([west, south, east, north], { padding: PADDING, maxZoom: CLOSEST_ZOOM, animate })
}
