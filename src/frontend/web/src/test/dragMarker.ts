import { act } from '@testing-library/react'
import type { MarkerDragEvent } from 'react-map-gl/maplibre'
import { shownMarkers } from './drawnMaps.ts'

/** A point in WGS 84 degrees, as a dispatcher would drop a marker on it. */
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
 * Drops the draggable marker drawn last at a point, as MapLibre ends a drag: its `onDragEnd` gets
 * the point as a `lngLat`, longitude first, which is the order a swap would get wrong.
 */
export function dragMarkerTo({ latitude, longitude }: DroppedAt): void {
  const { onDragEnd } = draggableMarker()
  // Only `lngLat` is read: the rest of the event is MapLibre's marker, which jsdom can't build.
  const event = { lngLat: { lng: longitude, lat: latitude } } as unknown as MarkerDragEvent
  act(() => onDragEnd?.(event))
}
