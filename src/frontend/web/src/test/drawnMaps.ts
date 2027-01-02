import type {
  LayerProps,
  MapProps,
  MarkerProps,
  PopupProps,
  SourceProps,
} from 'react-map-gl/maplibre'

/**
 * The props of every render of a map in `mapLibreStub.tsx` since the current test began, oldest
 * first, so a test can read what a map was given. `setup.ts` empties it after each test.
 */
export const drawnMaps: MapProps[] = []

/** A box of the map, as west, south, east and north. */
export type MapBox = readonly [west: number, south: number, east: number, north: number]

/** How a map is moved to show a box, as far as the app says it. */
export interface MapFitOptions {
  readonly padding?: number
  readonly maxZoom?: number
  readonly animate?: boolean
}

/**
 * What `mapLibreStub.tsx` has drawn on its maps since the current test began: the props of every
 * render of a source, a layer, a marker and a popup, and each box a map was moved to show, with how,
 * oldest first. `setup.ts` empties it after each test.
 */
export const drawnOnMaps = {
  sources: [] as SourceProps[],
  layers: [] as LayerProps[],
  markers: [] as MarkerProps[],
  popups: [] as PopupProps[],
  fits: [] as { readonly box: MapBox; readonly options: MapFitOptions }[],
}

/**
 * The props of each marker on a map now, as it last rendered, in the order the markers first drew:
 * a marker leaves it when it unmounts, so a test reads what a user would find, never a marker that
 * is gone. `drawnOnMaps.markers` keeps every render instead.
 */
export const shownMarkers = new Map<object, MarkerProps>()

/** Forgets every map, and what was drawn on it. */
export function forgetDrawnMaps(): void {
  drawnMaps.length = 0
  for (const drawn of Object.values(drawnOnMaps)) {
    drawn.length = 0
  }
  shownMarkers.clear()
}
