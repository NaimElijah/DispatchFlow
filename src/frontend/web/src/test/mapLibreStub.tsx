import { useEffect, useMemo, useState, type ReactNode } from 'react'
import type {
  AttributionControlProps,
  LayerProps,
  MapProps,
  MarkerProps,
  PopupProps,
  SourceProps,
} from 'react-map-gl/maplibre'
import { drawnMaps, drawnOnMaps, shownMarkers } from './drawnMaps.ts'
import { MapAroundContext, useMapAround } from './mapAround.ts'

/**
 * react-map-gl's MapLibre components as every test sees them, put in place by `setup.ts`: jsdom has
 * no WebGL, so a real map draws nothing and fails. The stand-in shows what a user would find
 * without the drawing: the map's named region, its buttons, its credits and its children, as
 * react-map-gl and MapLibre place them. As in the real one, what goes on a map breaks the page outside
 * one. A browser test draws the real map (#187).
 */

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
  // The labels it was created with, which its buttons read, as MapLibre's controls do.
  const around = useMemo(() => ({ locale }), [locale])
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
        <MapAroundContext.Provider value={around}>
          <div>{props.children}</div>
        </MapAroundContext.Provider>
      )}
    </div>
  )
}

/** Stands in for `NavigationControl`: its three buttons, named from the map's locale. */
export function NavigationControl() {
  const { locale } = useMapAround('NavigationControl')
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
  useMapAround('AttributionControl')
  if (compact !== false) {
    return null
  }
  const credits = typeof customAttribution === 'string' ? [customAttribution] : customAttribution
  return <div>{credits?.join(' | ')}</div>
}

/** Stands in for `Source`: its data goes to `drawnOnMaps`, and its layers render inside it. */
export function Source(props: SourceProps & { children?: ReactNode }) {
  useMapAround('Source')
  drawnOnMaps.sources.push(props)
  return <>{props.children}</>
}

/** Stands in for `Layer`, which draws on the canvas alone: a user finds nothing of it here. */
export function Layer(props: LayerProps) {
  useMapAround('Layer')
  drawnOnMaps.layers.push(props)
  return null
}

/**
 * Stands in for `Popup`: what it holds, which MapLibre shows over the map as page content, and its
 * close button, which calls `onClose` as MapLibre's does.
 */
export function Popup({ children, onClose }: PopupProps) {
  useMapAround('Popup')
  return (
    <div role="dialog">
      {children}
      <button type="button" aria-label="Close popup" onClick={() => onClose?.({} as never)} />
    </div>
  )
}

/**
 * Stands in for `Marker`: what it holds, which MapLibre places over the map as page content. Every
 * render's props go to `drawnOnMaps.markers`, and the latest to `shownMarkers` until it unmounts.
 */
export function Marker(props: MarkerProps) {
  useMapAround('Marker')
  drawnOnMaps.markers.push(props)
  const [self] = useState(() => ({}))
  shownMarkers.set(self, props)
  useEffect(
    () => () => {
      shownMarkers.delete(self)
    },
    [self],
  )
  return <div>{props.children}</div>
}
