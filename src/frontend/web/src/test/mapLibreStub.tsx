import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'
import type {
  AttributionControlProps,
  LayerProps,
  MapProps,
  MarkerProps,
  SourceProps,
} from 'react-map-gl/maplibre'
import { drawnMaps, drawnOnMaps } from './drawnMaps.ts'

/**
 * react-map-gl's MapLibre components as every test sees them, put in place by `setup.ts`: jsdom has
 * no WebGL, so a real map draws nothing and fails. The stand-in shows what a user would find
 * without the drawing: the map's named region, its buttons, its credits and its children, as
 * react-map-gl and MapLibre place them. A browser test draws the real map (#187).
 */

/** The labels the map was created with, which its buttons read, as MapLibre's controls do. */
const MapLocale = createContext<Record<string, string> | undefined>(undefined)

/**
 * Stands in for `Map`: the region MapLibre's canvas is, named as its locale names it when created,
 * since MapLibre reads `locale` only then. As react-map-gl does, it waits for `mapLib`, then renders
 * the children beside the canvas, not inside it; a failed `mapLib` is logged and draws nothing.
 * Every render's props go to `drawnMaps`.
 */
export function Map(props: MapProps & { children?: ReactNode }) {
  drawnMaps.push(props)
  const [locale] = useState(props.locale)
  const [mapLib] = useState(props.mapLib)
  const [created, setCreated] = useState(false)
  useEffect(() => {
    let mounted = true
    Promise.resolve(mapLib).then(
      () => {
        if (mounted) {
          setCreated(true)
        }
      },
      (error: unknown) => {
        console.error(error)
      },
    )
    return () => {
      mounted = false
    }
  }, [mapLib])
  return (
    <div>
      <div role="region" aria-label={locale?.['Map.Title']} />
      {created && (
        <MapLocale.Provider value={locale}>
          <div>{props.children}</div>
        </MapLocale.Provider>
      )}
    </div>
  )
}

/** Stands in for `NavigationControl`: its three buttons, named from the map's locale. */
export function NavigationControl() {
  const locale = useContext(MapLocale)
  return (
    <div>
      {[
        'NavigationControl.ZoomIn',
        'NavigationControl.ZoomOut',
        'NavigationControl.ResetBearing',
      ].map((key) => (
        <button key={key} type="button" aria-label={locale?.[key]} />
      ))}
    </div>
  )
}

/**
 * Stands in for `AttributionControl`: its custom credits, as text, only when kept open. MapLibre
 * collapses them behind a button on a map 640 px wide or less, at the first drag, unless `compact`
 * is `false`, and jsdom has no width to tell.
 */
export function AttributionControl({ customAttribution, compact }: AttributionControlProps) {
  if (compact !== false) {
    return null
  }
  const credits = typeof customAttribution === 'string' ? [customAttribution] : customAttribution
  return <div>{credits?.join(' | ')}</div>
}

/** Stands in for `Source`: its data goes to `drawnOnMaps`, and its layers render inside it. */
export function Source(props: SourceProps & { children?: ReactNode }) {
  drawnOnMaps.sources.push(props)
  return <>{props.children}</>
}

/** Stands in for `Layer`, which draws on the canvas alone: a user finds nothing of it here. */
export function Layer(props: LayerProps) {
  drawnOnMaps.layers.push(props)
  return null
}

/** Stands in for `Marker`: what it holds, which MapLibre places over the map as page content. */
export function Marker(props: MarkerProps) {
  drawnOnMaps.markers.push(props)
  return <div>{props.children}</div>
}
