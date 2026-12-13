import type { MapProps } from 'react-map-gl/maplibre'

/**
 * The props of each map `mapLibreStub.tsx` has drawn since the current test began, oldest first,
 * so a test can read what a map was given. `setup.ts` empties it after each test.
 */
export const drawnMaps: MapProps[] = []
