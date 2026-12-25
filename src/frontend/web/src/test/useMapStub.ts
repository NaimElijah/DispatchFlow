import { useContext } from 'react'
import { drawnOnMaps, type MapBox, type MapFitOptions } from './drawnMaps.ts'
import { MapAroundContext } from './mapAround.ts'

/** An event a test sends to the map, as far as the app reads one. */
interface MapEvent {
  /** What the user did, when it was the user who moved the map. */
  readonly originalEvent?: Event
  /** The features under the pointer, for an event on a layer: what MapLibre gives a click on one. */
  readonly features?: readonly { readonly properties: Record<string, unknown> }[]
}

type Listener = (event: MapEvent) => void

const listeners = new Set<{
  readonly type: string
  /** The layer it listens on, as MapLibre's `on(type, layerId, listener)`, or none for the map. */
  readonly layer: string | undefined
  readonly listener: Listener
}>()

/** MapLibre's `on` and `off` take a layer's ID before the listener, or the listener alone. */
function entryOf(type: string, layerOrListener: string | Listener, listener?: Listener) {
  return typeof layerOrListener === 'string'
    ? { type, layer: layerOrListener, listener: listener as Listener }
    : { type, layer: undefined, listener: layerOrListener }
}

/** The one map every test's `useMap` gives: it records what it is told to show, and who listens. */
const currentMap = {
  fitBounds: (box: MapBox, options: MapFitOptions = {}) => {
    drawnOnMaps.fits.push({ box, options })
  },
  on: (type: string, layerOrListener: string | Listener, listener?: Listener) => {
    listeners.add(entryOf(type, layerOrListener, listener))
  },
  off: (type: string, layerOrListener: string | Listener, listener?: Listener) => {
    const gone = entryOf(type, layerOrListener, listener)
    for (const entry of listeners) {
      if (
        entry.type === gone.type &&
        entry.layer === gone.layer &&
        entry.listener === gone.listener
      ) {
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

/** Sends an event to whoever listens for it on the map as a whole, as MapLibre does. */
export function fireOnMap(type: string, event: MapEvent = {}): void {
  for (const entry of listeners) {
    if (entry.type === type && entry.layer === undefined) {
      entry.listener(event)
    }
  }
}

/** Sends an event on one layer, such as a click on its features, to whoever listens on it. */
export function fireOnLayer(type: string, layer: string, event: MapEvent): void {
  for (const entry of listeners) {
    if (entry.type === type && entry.layer === layer) {
      entry.listener(event)
    }
  }
}
