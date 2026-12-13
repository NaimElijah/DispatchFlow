import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?worker&url'
import { Protocol } from 'pmtiles'

/** The MapLibre module, as `import('maplibre-gl')` gives it. */
export type MapLibreModule = typeof import('maplibre-gl')

let loading: Promise<MapLibreModule> | undefined

/**
 * Loads MapLibre once, and sets it up before the first map draws: the `pmtiles://` protocol that
 * reads our tiles file by range requests, and its worker as a file Vite emits, which MapLibre 6
 * can't find on its own once bundled. Every map passes the result as react-map-gl's `mapLib`, so
 * MapLibre loads only when a page first shows a map.
 *
 * @returns the same promise on every call while it hasn't failed
 * @throws (the promise rejects) when the module can't be fetched or set up; the next call tries
 *   again, so a map mounted after the failure loads it afresh
 */
export function loadMapLibre(): Promise<MapLibreModule> {
  loading ??= import('maplibre-gl')
    .then((maplibre) => {
      maplibre.addProtocol('pmtiles', new Protocol().tile)
      maplibre.setWorkerUrl(workerUrl)
      return maplibre
    })
    .catch((error: unknown) => {
      loading = undefined
      throw error
    })
  return loading
}
