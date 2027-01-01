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

/** The IDs of the layers on the map now, which `mapLibreStub.tsx`'s `Layer` keeps. */
const layersOnMap = new Set<string>()

/** A picture the app draws for a map layer, as far as a test reads one. */
interface MapImage {
  readonly width: number
  readonly height: number
}

/** The pictures the app has given the map, by their IDs. */
const imagesOnMap = new Map<string, MapImage>()

/** What stands in for the canvas, of the map drawn last. */
let canvas: HTMLElement | undefined

/** The middle of the map drawn last, as MapLibre gives it, or `undefined` before a map opened. */
let centre: { readonly lng: number; readonly lat: number } | undefined

const listeners = new Set<{
  readonly type: string
  /** The layer it listens on, as MapLibre's `on(type, layerId, listener)`, or none for the map. */
  readonly layer: string | undefined
  readonly listener: Listener
}>()

/** MapLibre's `on` and `off` take a layer's ID before the listener, or the listener alone. */
function toListenerEntry(type: string, layerOrListener: string | Listener, listener?: Listener) {
  return typeof layerOrListener === 'string'
    ? { type, layer: layerOrListener, listener: listener as Listener }
    : { type, layer: undefined, listener: layerOrListener }
}

/**
 * The one map every test's `useMap` and every `Map`'s `ref` gives: it records what it is told to show,
 * and who listens.
 */
export const currentMap = {
  /** A layer that is on the map, or `undefined`, as MapLibre answers. */
  getLayer: (id: string) => (layersOnMap.has(id) ? { id } : undefined),
  hasImage: (id: string) => imagesOnMap.has(id),
  addImage: (id: string, image: MapImage) => {
    imagesOnMap.set(id, image)
  },
  getCanvas: () => {
    if (canvas === undefined) {
      throw new Error('No map was drawn')
    }
    return canvas
  },
  getCenter: () => {
    if (centre === undefined) {
      throw new Error('No map was opened')
    }
    return centre
  },
  fitBounds: (box: MapBox, options: MapFitOptions = {}) => {
    drawnOnMaps.fits.push({ box, options })
  },
  on: (type: string, layerOrListener: string | Listener, listener?: Listener) => {
    listeners.add(toListenerEntry(type, layerOrListener, listener))
  },
  off: (type: string, layerOrListener: string | Listener, listener?: Listener) => {
    const gone = toListenerEntry(type, layerOrListener, listener)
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

/** The picture a map layer names, or `undefined` when nobody gave it to the map. */
export function imageOnMap(id: string): MapImage | undefined {
  return imagesOnMap.get(id)
}

/**
 * Makes an element stand in for the canvas of a new map, which has no pictures: the app can move the
 * focus to it, and the map still gives it once it is gone from the page, as MapLibre does. As the real
 * one, it is a stop of the Tab key.
 */
export function standInForCanvas(element: HTMLElement | null): void {
  if (element !== null) {
    element.tabIndex = 0
    imagesOnMap.clear()
    canvas = element
  }
}

/** Moves the map's middle to a point, as opening it there does, or panning it with the arrow keys. */
export function centreMapAt({
  latitude,
  longitude,
}: {
  readonly latitude: number
  readonly longitude: number
}): void {
  centre = { lng: longitude, lat: latitude }
}

/**
 * Puts a layer on the map, and says so with `styledata`, as MapLibre does.
 *
 * @returns what takes the layer off again
 */
export function putLayerOnMap(id: string): () => void {
  layersOnMap.add(id)
  fireOnMap('styledata')
  return () => {
    layersOnMap.delete(id)
    fireOnMap('styledata')
  }
}

/** Whether anything listens for an event on one layer: a component does once its effects have run. */
export function isListenedToOnLayer(type: string, layer: string): boolean {
  return [...listeners].some((entry) => entry.type === type && entry.layer === layer)
}

/** Whether anything listens for an event on the map as a whole. */
export function isListenedToOnMap(type: string): boolean {
  return [...listeners].some((entry) => entry.type === type && entry.layer === undefined)
}

/** Sends an event on one layer, such as a click on its features, to whoever listens on it. */
export function fireOnLayer(type: string, layer: string, event: MapEvent): void {
  for (const entry of listeners) {
    if (entry.type === type && entry.layer === layer) {
      entry.listener(event)
    }
  }
}
