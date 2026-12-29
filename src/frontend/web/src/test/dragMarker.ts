import { act } from '@testing-library/react'
import type { MapLayerMouseEvent, MarkerDragEvent } from 'react-map-gl/maplibre'
import { drawnMaps, shownMarkers } from './drawnMaps.ts'
import { currentMap } from './useMapStub.ts'

/** A point in WGS 84 degrees, as a dispatcher would drop a marker on it, or click it. */
export interface DroppedAt {
  readonly latitude: number
  readonly longitude: number
}

/**
 * The props of the draggable marker on the map now, the last drawn if there are several: the one a
 * dispatcher can drag.
 *
 * @throws Error when no marker on the map can be dragged
 */
export function draggableMarker() {
  const marker = [...shownMarkers.values()].findLast((props) => props.draggable === true)
  if (marker === undefined) {
    throw new Error('No draggable marker is drawn.')
  }
  return marker
}

/**
 * Drops a marker, the draggable one drawn last if none is given, at a point, as MapLibre ends a drag:
 * its `onDragEnd` gets the point as a `lngLat`, longitude first, which is the order a swap would get
 * wrong.
 */
export function dragMarkerTo(
  { latitude, longitude }: DroppedAt,
  { onDragEnd } = draggableMarker(),
): void {
  // Only `lngLat` is read: the rest of the event is MapLibre's marker, which jsdom can't build.
  const event = { lngLat: { lng: longitude, lat: latitude } } as unknown as MarkerDragEvent
  act(() => onDragEnd?.(event))
}

/**
 * Clicks the map drawn last at a point, as MapLibre tells of a click or a tap: its `onClick` gets the
 * point as a `lngLat`, and the canvas as what was clicked. A drag of the map sends none.
 */
export function clickMapAt({ latitude, longitude }: DroppedAt): void {
  // Only what the app reads: the rest of the event is MapLibre's, which jsdom can't build.
  const event = {
    lngLat: { lng: longitude, lat: latitude },
    target: currentMap,
    originalEvent: { target: currentMap.getCanvas() },
  } as unknown as MapLayerMouseEvent
  act(() => drawnMaps.at(-1)?.onClick?.(event))
}
