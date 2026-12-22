import { drawnOnMaps, type MapBox } from './drawnMaps.ts'

/** The one map every test's `useMap` gives: it records what it is told to show. */
const currentMap = {
  fitBounds: (box: MapBox) => {
    drawnOnMaps.boxesShown.push(box)
  },
}

/**
 * Stands in for react-map-gl's `useMap`, called inside a map: the map that holds the caller. It is
 * apart from `mapLibreStub.tsx`, whose components are put in place beside it by `setup.ts`.
 */
export function useMap() {
  return { current: currentMap }
}
