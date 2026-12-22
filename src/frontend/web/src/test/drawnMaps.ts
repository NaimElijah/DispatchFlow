import type { LayerProps, MapProps, MarkerProps, SourceProps } from 'react-map-gl/maplibre'

/**
 * The props of each map `mapLibreStub.tsx` has drawn since the current test began, oldest first,
 * so a test can read what a map was given. `setup.ts` empties it after each test.
 */
export const drawnMaps: MapProps[] = []

/** A box of the map, as west, south, east and north. */
export type MapBox = readonly [west: number, south: number, east: number, north: number]

/**
 * What `mapLibreStub.tsx` has drawn on its maps since the current test began: the props of every
 * render of a source, a layer and a marker, and each box a map was moved to show, oldest first.
 * `setup.ts` empties it after each test.
 */
export const drawnOnMaps = {
  sources: [] as SourceProps[],
  layers: [] as LayerProps[],
  markers: [] as MarkerProps[],
  boxesShown: [] as MapBox[],
}

/** Forgets every map, and what was drawn on it. */
export function forgetDrawnMaps(): void {
  drawnMaps.length = 0
  for (const drawn of Object.values(drawnOnMaps)) {
    drawn.length = 0
  }
}
