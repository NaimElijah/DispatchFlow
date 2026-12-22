import { useContext } from 'react'
import { drawnOnMaps, type MapBox, type MapFitOptions } from './drawnMaps.ts'
import { MapAroundContext } from './mapAround.ts'

/** An event a test sends to the map, as far as the app reads one. */
interface MapEvent {
  /** What the user did, when it was the user who moved the map. */
  readonly originalEvent?: Event
}

const listeners = new Set<{ readonly type: string; readonly listener: (event: MapEvent) => void }>()

/** The one map every test's `useMap` gives: it records what it is told to show, and who listens. */
const currentMap = {
  fitBounds: (box: MapBox, options: MapFitOptions = {}) => {
    drawnOnMaps.fits.push({ box, options })
  },
  on: (type: string, listener: (event: MapEvent) => void) => {
    listeners.add({ type, listener })
  },
  off: (type: string, listener: (event: MapEvent) => void) => {
    for (const entry of listeners) {
      if (entry.type === type && entry.listener === listener) {
        listeners.delete(entry)
      }
    }
  },
}

/**
 * Stands in for react-map-gl's `useMap`: the map that holds the caller, or none outside a map. It is
 * apart from `mapLibreStub.tsx`, whose components are put in place beside it by `setup.ts`.
 */
export function useMap() {
  return { current: useContext(MapAroundContext) && currentMap }
}

/** Sends an event to whoever listens for it on the map, as MapLibre does. */
export function fireOnMap(type: string, event: MapEvent = {}): void {
  for (const entry of listeners) {
    if (entry.type === type) {
      entry.listener(event)
    }
  }
}
