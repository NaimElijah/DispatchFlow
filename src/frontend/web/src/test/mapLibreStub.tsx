import {
  useEffect,
  useImperativeHandle,
  useMemo,
  useRef,
  useState,
  type ReactNode,
  type Ref,
} from 'react'
import type {
  AttributionControlProps,
  LayerProps,
  MapProps,
  MapRef,
  MarkerProps,
  PopupProps,
  SourceProps,
} from 'react-map-gl/maplibre'
import { drawnMaps, drawnOnMaps, shownMarkers } from './drawnMaps.ts'
import { MapAroundContext, useMapAround } from './mapAround.ts'
import {
  centreMapAt,
  currentMap,
  fireOnMap,
  putLayerOnMap,
  standInForCanvas,
  useMap,
} from './useMapStub.ts'

/**
 * react-map-gl's MapLibre components as every test sees them, put in place by `setup.ts`: jsdom has
 * no WebGL, so a real map draws nothing and fails. The stand-in shows what a user would find
 * without the drawing: the map's named region, its buttons, its credits and its children, as
 * react-map-gl and MapLibre place them. As in the real one, what goes on a map breaks the page outside
 * one. A browser test in `tests/e2e/` draws the real map.
 */

/**
 * Stands in for `Map`: the region MapLibre's canvas is, named as its locale names it when created,
 * since MapLibre reads `locale` only then. As react-map-gl does, it waits for `mapLib`, then renders
 * the children beside the canvas, not inside it; a failed `mapLib` is logged and draws nothing.
 * Its `ref` gives the map once created, whose middle is where it opened until a test moves it. Every
 * render's props go to `drawnMaps`.
 */
export function Map({ ref, ...props }: MapProps & { children?: ReactNode; ref?: Ref<MapRef> }) {
  drawnMaps.push(props)
  const [locale] = useState(props.locale)
  const [mapLib] = useState(props.mapLib)
  const [openedAt] = useState(props.initialViewState)
  const [created, setCreated] = useState(false)
  // The labels it was created with, which its buttons read, as MapLibre's controls do.
  const around = useMemo(() => ({ locale }), [locale])
  // Only what the app calls is there, not all of MapLibre's map.
  useImperativeHandle(ref, () => (created ? (currentMap as unknown as MapRef) : null)!, [created])
  useEffect(() => {
    if (openedAt?.latitude !== undefined && openedAt.longitude !== undefined) {
      centreMapAt({ latitude: openedAt.latitude, longitude: openedAt.longitude })
    }
  }, [openedAt])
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
      fireOnMap('remove')
    }
  }, [mapLib])
  return (
    <div>
      <div ref={standInForCanvas} role="region" aria-label={locale?.['Map.Title']} />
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

/**
 * Stands in for `Layer`, which draws on the canvas alone: a user finds nothing of it here. The map has
 * it, by its ID, until it unmounts.
 */
export function Layer(props: LayerProps) {
  useMapAround('Layer')
  drawnOnMaps.layers.push(props)
  const { id } = props
  useEffect(() => (id === undefined ? undefined : putLayerOnMap(id)), [id])
  return null
}

/**
 * Stands in for `Popup`: what it holds, which MapLibre shows over the map as page content, with no
 * role. Unless told not to, it takes the focus as it opens and has a close button of its own, named
 * from the map's locale. That button, and the map's going, close it for good: react-map-gl opens no
 * popup again until a new one mounts. Every render's props go to `drawnOnMaps.popups`.
 */
export function Popup(props: PopupProps) {
  const { children, closeButton = true, focusAfterOpen = true, onClose } = props
  const { locale } = useMapAround('Popup')
  drawnOnMaps.popups.push(props)
  const { current: map } = useMap()
  const [isOpen, setIsOpen] = useState(true)
  const content = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (focusAfterOpen) {
      content.current?.querySelector('button')?.focus()
    }
  }, [focusAfterOpen])
  useEffect(() => {
    const callOnClose = () => onClose?.({} as never)
    map?.on('remove', callOnClose)
    return () => map?.off('remove', callOnClose)
  }, [map, onClose])
  if (!isOpen) {
    return null
  }
  return (
    <div ref={content}>
      {children}
      {closeButton && (
        <button
          type="button"
          aria-label={locale?.['Popup.Close']}
          onClick={() => {
            setIsOpen(false)
            onClose?.({} as never)
          }}
        />
      )}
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
