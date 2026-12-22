import type { MapProps, MarkerProps } from 'react-map-gl/maplibre'

/**
 * The props of each map `mapLibreStub.tsx` has drawn since the current test began, oldest first,
 * so a test can read what a map was given. `setup.ts` empties it after each test.
 */
export const drawnMaps: MapProps[] = []

/**
 * The props of each marker `mapLibreStub.tsx` has drawn since the current test began, oldest first,
 * so a test can read where a marker sits and drag it with `dragMarkerTo`. `setup.ts` empties it
 * after each test.
 */
export const drawnMarkers: MarkerProps[] = []
